package com.medusa.modules.inventory.service;

import com.medusa.contracts.audit.AuditRecorder;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.inventory.api.AvailableStock;
import com.medusa.modules.inventory.api.IssuedStock;
import com.medusa.modules.inventory.api.ReservationLine;
import com.medusa.modules.inventory.api.ReservedIssueLine;
import com.medusa.modules.inventory.api.ReservedStock;
import com.medusa.modules.inventory.api.StockCommandRefusedException;
import com.medusa.modules.inventory.api.StockCommandRefusedException.Reason;
import com.medusa.modules.inventory.api.StockIssue;
import com.medusa.modules.inventory.api.StockReservationRequest;
import com.medusa.modules.inventory.api.StockReservations;
import com.medusa.modules.inventory.domain.NewStockDocument;
import com.medusa.modules.inventory.domain.NewStockLine;
import com.medusa.modules.inventory.domain.StockDocumentType;
import com.medusa.modules.inventory.entity.Product;
import com.medusa.modules.inventory.entity.StockDocument;
import com.medusa.modules.inventory.repository.ProductRepository;
import com.medusa.modules.inventory.repository.StockDocumentRepository;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Stock reservations for other modules (decision 38). A reservation belongs to a holder and is
 * always for one product in one warehouse. The balance row's {@code reserved} is the sum of its
 * reservations; both change only while that row is locked, and rows are locked in the same order
 * as postings lock them, so nothing can be reserved or issued twice and nothing deadlocks.
 */
@Service
public class StockReservationService implements StockReservations {

    private final StockPostingService posting;
    private final StockBalances balances;
    private final StockCommandLog log;
    private final StockDocumentRepository documents;
    private final ProductRepository products;
    private final JdbcClient jdbc;
    private final AuditRecorder audit;
    private final Clock clock;

    StockReservationService(StockPostingService posting, StockBalances balances, StockCommandLog log,
            StockDocumentRepository documents, ProductRepository products, JdbcClient jdbc, AuditRecorder audit,
            Clock clock) {
        this.posting = posting;
        this.balances = balances;
        this.log = log;
        this.documents = documents;
        this.products = products;
        this.jdbc = jdbc;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public List<AvailableStock> availability(AuthenticatedUser caller, UUID warehouseId, Collection<UUID> productIds) {
        UUID organization = caller.organizationId();
        List<AvailableStock> found = new ArrayList<>();
        for (UUID productId : new TreeSet<>(productIds)) {
            if (products.findByIdAndOrganizationId(productId, organization).isEmpty()) {
                continue;
            }
            StockBalances.Totals totals = jdbc.sql("""
                    select coalesce(sum(on_hand), 0) as on_hand, coalesce(sum(reserved), 0) as reserved,
                        coalesce(sum(inspection), 0) as inspection, coalesce(sum(blocked), 0) as blocked
                    from inventory_stock_balances
                    where organization_id = :organization and product_id = :product and warehouse_id = :warehouse
                      and location_id is null""")
                    .param("organization", organization)
                    .param("product", productId)
                    .param("warehouse", warehouseId)
                    .query(StockBalances.Totals.class).single();
            found.add(new AvailableStock(productId, warehouseId, totals.onHand(), totals.reserved(),
                    totals.inspection(), totals.blocked(), totals.available().max(BigDecimal.ZERO)));
        }
        return found;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public List<ReservedStock> reserve(AuthenticatedUser caller, StockReservationRequest request) {
        UUID organization = caller.organizationId();
        requireLines(request.lines());
        requireWarehouse(organization, request.warehouseId());
        Map<String, Wanted> wanted = new LinkedHashMap<>();
        int number = 0;
        for (ReservationLine line : request.lines()) {
            String prefix = "Line " + ++number + ": ";
            requireHolder(line.holder(), prefix);
            if (line.quantity() == null || line.quantity().signum() < 0) {
                throw refused(prefix + "the quantity must be zero or more.");
            }
            BigDecimal base = line.quantity().signum() == 0 ? BigDecimal.ZERO
                    : convert(organization, prefix, line.productId(), line.unitId(), line.quantity()).baseQuantity();
            Product product = products.findByIdAndOrganizationId(line.productId(), organization)
                    .orElseThrow(() -> refused(prefix + "the product does not exist."));
            if (wanted.put(line.holder(), new Wanted(line.holder(), product,
                    new StockIdentity(organization, product.getId(), request.warehouseId(), null), base)) != null) {
                throw refused(prefix + "holder " + line.holder() + " is named twice.");
            }
        }
        Instant now = now();
        Map<StockIdentity, StockBalances.Totals> totals = lock(wanted.values().stream().map(Wanted::stock).toList(), now);
        // Read under the lock, so no other transaction changes them until this one ends.
        Map<String, Held> held = held(organization, wanted.keySet());
        for (Wanted line : wanted.values()) {
            Held earlier = held.get(line.holder());
            if (earlier != null && !earlier.stock().equals(line.stock())) {
                throw refused("Holder " + line.holder() + " already reserves another product or warehouse.");
            }
        }
        Map<StockIdentity, BigDecimal> reserved = new TreeMap<>();
        totals.forEach((stock, total) -> reserved.put(stock, total.reserved()));
        List<ReservedStock> result = new ArrayList<>();
        for (Wanted line : wanted.values()) {
            BigDecimal before = held.containsKey(line.holder()) ? held.get(line.holder()).quantity() : BigDecimal.ZERO;
            BigDecimal onHand = totals.get(line.stock()).onHand();
            StockBalances.Totals total = totals.get(line.stock());
            // What is free for this holder: everything not reserved by others and not held.
            BigDecimal free = onHand.subtract(reserved.get(line.stock())).subtract(total.inspection())
                    .subtract(total.blocked()).add(before).max(BigDecimal.ZERO);
            BigDecimal granted = line.quantity().min(free);
            if (granted.compareTo(line.quantity()) < 0 && !request.partial()) {
                throw new StockCommandRefusedException(Reason.NOT_ENOUGH_STOCK, "Not enough available stock of "
                        + line.product().getCode() + ": " + plain(line.quantity()) + " wanted, " + plain(free)
                        + " available.");
            }
            reserved.merge(line.stock(), granted.subtract(before), BigDecimal::add);
            store(organization, line, granted, now);
            result.add(new ReservedStock(line.holder(), line.quantity(), granted));
        }
        reserved.forEach((stock, total) -> {
            if (total.compareTo(totals.get(stock).reserved()) != 0) {
                balances.setReserved(stock, total, now);
            }
        });
        audit.record(caller, "inventory.stock.reserved", "inventory-warehouse:" + request.warehouseId(),
                result.size() + (result.size() == 1 ? " holder" : " holders"));
        return result;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void release(AuthenticatedUser caller, Collection<String> holders) {
        UUID organization = caller.organizationId();
        Map<String, Held> held = held(organization, new TreeSet<>(holders));
        if (held.isEmpty()) {
            return;
        }
        Instant now = now();
        Map<StockIdentity, StockBalances.Totals> totals = lock(held.values().stream().map(Held::stock).toList(), now);
        // Read again under the lock; a reservation's stock never changes, only its quantity.
        held = held(organization, held.keySet());
        Map<StockIdentity, BigDecimal> reserved = new TreeMap<>();
        totals.forEach((stock, total) -> reserved.put(stock, total.reserved()));
        for (Held reservation : held.values()) {
            reserved.merge(reservation.stock(), reservation.quantity().negate(), BigDecimal::add);
            delete(organization, reservation.holder());
        }
        reserved.forEach((stock, total) -> balances.setReserved(stock, total.max(BigDecimal.ZERO), now));
        audit.record(caller, "inventory.stock.released", "inventory-reservations",
                held.size() + (held.size() == 1 ? " holder" : " holders"));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ReservedStock> reservations(AuthenticatedUser caller, Collection<String> holders) {
        return held(caller.organizationId(), new TreeSet<>(holders)).values().stream()
                .map(held -> new ReservedStock(held.holder(), held.quantity(), held.quantity())).toList();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public IssuedStock issue(AuthenticatedUser caller, StockIssue issue) {
        UUID organization = caller.organizationId();
        if (issue.key() == null || !StockCommandService.KEY.matcher(issue.key()).matches()) {
            throw new IllegalArgumentException("Not a valid stock command key: " + issue.key());
        }
        requireLines(issue.lines());
        List<Object> parts = new ArrayList<>(List.of("reserved-issue", String.valueOf(issue.warehouseId()),
                String.valueOf(Texts.optional(issue.reference())), String.valueOf(Texts.optional(issue.note()))));
        Set<String> names = new HashSet<>();
        for (ReservedIssueLine line : issue.lines()) {
            requireHolder(line.holder(), "");
            if (!names.add(line.holder())) {
                throw refused("Holder " + line.holder() + " is named twice.");
            }
            parts.add(line.holder());
            parts.add(String.valueOf(line.unitId()));
            // 5 and 5.00 are the same quantity.
            parts.add(line.quantity() == null ? "" : line.quantity().stripTrailingZeros().toPlainString());
        }
        try {
            Optional<UUID> earlier = log.claim(caller, issue.key(), StockCommandService.hash(parts.toArray()));
            UUID id = earlier.orElseGet(() -> post(caller, issue));
            StockDocument document = documents.findByIdAndOrganizationId(id, organization).orElseThrow();
            return new IssuedStock(document.getId(), document.getPostingDate());
        } catch (ResponseStatusException exception) {
            if (exception.getStatusCode().isSameCodeAs(HttpStatus.CONFLICT)) {
                throw new StockCommandRefusedException(Reason.KEY_REUSED, exception.getReason());
            }
            if (exception.getStatusCode().isSameCodeAs(HttpStatus.UNPROCESSABLE_CONTENT)) {
                throw new StockCommandRefusedException(Reason.NOT_ALLOWED, exception.getReason());
            }
            throw exception;
        }
    }

    /** Lowers the reservations, then posts the issue, so the posting may take the stock they held. */
    private UUID post(AuthenticatedUser caller, StockIssue issue) {
        UUID organization = caller.organizationId();
        Instant now = now();
        Map<String, Held> held = held(organization,
                issue.lines().stream().map(ReservedIssueLine::holder).toList());
        Map<String, BigDecimal> taken = new LinkedHashMap<>();
        List<NewStockLine> stockLines = new ArrayList<>();
        int number = 0;
        for (ReservedIssueLine line : issue.lines()) {
            String prefix = "Line " + ++number + ": ";
            Held reservation = held.get(line.holder());
            if (reservation == null) {
                throw refused(prefix + "nothing is reserved for " + line.holder() + ".");
            }
            if (!reservation.stock().warehouseId().equals(issue.warehouseId())) {
                throw refused(prefix + line.holder() + " reserves stock in another warehouse.");
            }
            if (line.quantity() == null || line.quantity().signum() <= 0) {
                throw refused(prefix + "the quantity must be above zero.");
            }
            taken.put(line.holder(), convert(organization, prefix, reservation.stock().productId(), line.unitId(),
                    line.quantity()).baseQuantity());
            stockLines.add(new NewStockLine(reservation.stock().productId(), line.unitId(), line.quantity(), null));
        }
        Map<StockIdentity, StockBalances.Totals> totals = lock(held.values().stream().map(Held::stock).toList(), now);
        // Read again under the lock: another transaction may have changed them meanwhile.
        Map<String, Held> current = held(organization, taken.keySet());
        Map<StockIdentity, BigDecimal> reserved = new TreeMap<>();
        totals.forEach((stock, total) -> reserved.put(stock, total.reserved()));
        number = 0;
        for (Map.Entry<String, BigDecimal> entry : taken.entrySet()) {
            number++;
            Held reservation = current.get(entry.getKey());
            BigDecimal has = reservation == null ? BigDecimal.ZERO : reservation.quantity();
            if (entry.getValue().compareTo(has) > 0) {
                throw refused("Line " + number + ": only " + plain(has) + " are reserved for " + entry.getKey() + ".");
            }
            BigDecimal rest = has.subtract(entry.getValue());
            if (rest.signum() == 0) {
                delete(organization, entry.getKey());
            } else {
                store(organization, new Wanted(entry.getKey(), null, reservation.stock(), rest), rest, now);
            }
            reserved.merge(reservation.stock(), entry.getValue().negate(), BigDecimal::add);
        }
        reserved.forEach((stock, total) -> balances.setReserved(stock, total, now));
        StockDocument draft = posting.createDraft(caller, new NewStockDocument(StockDocumentType.ISSUE,
                issue.warehouseId(), Texts.optional(issue.reference()), Texts.optional(issue.note()), stockLines),
                true);
        UUID posted = posting.post(caller, draft.getId()).getId();
        log.complete(caller, issue.key(), posted);
        return posted;
    }

    /** Creates missing balance rows, then locks them in the order postings use. */
    private Map<StockIdentity, StockBalances.Totals> lock(Collection<StockIdentity> stocks, Instant now) {
        Set<StockIdentity> ordered = new TreeSet<>(stocks);
        ordered.forEach(stock -> balances.ensure(stock, now));
        Map<StockIdentity, StockBalances.Totals> locked = new TreeMap<>();
        for (StockIdentity stock : ordered) {
            locked.put(stock, balances.lockTotals(stock));
        }
        return locked;
    }

    private Map<String, Held> held(UUID organization, Collection<String> holders) {
        if (holders.isEmpty()) {
            return Map.of();
        }
        Map<String, Held> found = new HashMap<>();
        jdbc.sql("""
                select holder, product_id, warehouse_id, quantity from inventory_stock_reservations
                where organization_id = :organization and holder in (:holders)""")
                .param("organization", organization)
                .param("holders", List.copyOf(holders))
                .query((row, index) -> new Held(row.getString("holder"),
                        new StockIdentity(organization, row.getObject("product_id", UUID.class),
                                row.getObject("warehouse_id", UUID.class), null),
                        row.getBigDecimal("quantity")))
                .list()
                .forEach(reservation -> found.put(reservation.holder(), reservation));
        return found;
    }

    private void store(UUID organization, Wanted line, BigDecimal quantity, Instant now) {
        if (quantity.signum() == 0) {
            delete(organization, line.holder());
            return;
        }
        jdbc.sql("""
                insert into inventory_stock_reservations
                    (id, organization_id, holder, product_id, warehouse_id, location_id, quantity, created_at, updated_at)
                values (:id, :organization, :holder, :product, :warehouse, null, :quantity, :now, :now)
                on conflict on constraint uq_inventory_stock_reservations_holder
                do update set quantity = excluded.quantity, updated_at = excluded.updated_at""")
                .param("id", UUID.randomUUID())
                .param("organization", organization)
                .param("holder", line.holder())
                .param("product", line.stock().productId())
                .param("warehouse", line.stock().warehouseId())
                .param("quantity", quantity)
                .param("now", Timestamp.from(now))
                .update();
    }

    private void delete(UUID organization, String holder) {
        jdbc.sql("delete from inventory_stock_reservations where organization_id = :organization and holder = :holder")
                .param("organization", organization)
                .param("holder", holder)
                .update();
    }

    private StockPostingService.Converted convert(UUID organization, String prefix, UUID productId, UUID unitId,
            BigDecimal quantity) {
        try {
            return posting.convert(organization, prefix, productId, unitId, quantity);
        } catch (ResponseStatusException exception) {
            throw refused(exception.getReason());
        }
    }

    private void requireWarehouse(UUID organization, UUID warehouseId) {
        try {
            posting.requireUsableWarehouse(organization, warehouseId);
        } catch (ResponseStatusException exception) {
            throw refused(exception.getReason());
        }
    }

    private static void requireLines(List<?> lines) {
        if (lines.isEmpty() || lines.size() > NewStockDocument.MAX_LINES) {
            throw refused("Give 1 to " + NewStockDocument.MAX_LINES + " lines.");
        }
    }

    private static void requireHolder(String holder, String prefix) {
        if (holder == null || !StockCommandService.KEY.matcher(holder).matches()) {
            throw new IllegalArgumentException(prefix + "not a valid reservation holder: " + holder);
        }
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static StockCommandRefusedException refused(String message) {
        return new StockCommandRefusedException(Reason.NOT_ALLOWED, message);
    }

    private static String plain(BigDecimal quantity) {
        return quantity.stripTrailingZeros().toPlainString();
    }

    private record Wanted(String holder, Product product, StockIdentity stock, BigDecimal quantity) {
    }

    private record Held(String holder, StockIdentity stock, BigDecimal quantity) {
    }
}
