package com.medusa.modules.inventory.service;

import com.medusa.contracts.audit.AuditRecorder;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.inventory.api.HeldIssueLine;
import com.medusa.modules.inventory.api.HeldStock;
import com.medusa.modules.inventory.api.HoldLine;
import com.medusa.modules.inventory.api.HoldState;
import com.medusa.modules.inventory.api.IssuedStock;
import com.medusa.modules.inventory.api.StockCommandRefusedException;
import com.medusa.modules.inventory.api.StockCommandRefusedException.Reason;
import com.medusa.modules.inventory.api.StockHoldRequest;
import com.medusa.modules.inventory.api.StockHolds;
import com.medusa.modules.inventory.api.StockScrap;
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
 * Held stock for other modules (decision 44): stock waiting for inspection or blocked. Built like
 * {@link StockReservationService}: a hold belongs to a holder and is always for one product in one
 * warehouse; the balance row's {@code inspection} and {@code blocked} are the sums of its holds, and
 * both change only while that row is locked, in the order postings lock rows. Each change is written
 * to the hold history.
 */
@Service
public class StockHoldService implements StockHolds {

    private final StockPostingService posting;
    private final StockBalances balances;
    private final StockCommandLog log;
    private final StockDocumentRepository documents;
    private final ProductRepository products;
    private final JdbcClient jdbc;
    private final AuditRecorder audit;
    private final Clock clock;

    StockHoldService(StockPostingService posting, StockBalances balances, StockCommandLog log,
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
    @Transactional(propagation = Propagation.MANDATORY)
    public List<HeldStock> hold(AuthenticatedUser caller, StockHoldRequest request) {
        UUID organization = caller.organizationId();
        if (request.state() == null) {
            throw new IllegalArgumentException("A hold needs a state.");
        }
        requireLines(request.lines());
        requireWarehouse(organization, request.warehouseId());
        String reference = Texts.optional(request.reference());
        String note = Texts.optional(request.note());
        if (reference != null && reference.length() > 100 || note != null && note.length() > 500) {
            throw refused("The reference can have at most 100 characters and the note at most 500.");
        }
        Map<String, Wanted> wanted = new LinkedHashMap<>();
        int number = 0;
        for (HoldLine line : request.lines()) {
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
                throw refused("Holder " + line.holder() + " already holds another product or warehouse.");
            }
        }
        Map<StockIdentity, Buckets> buckets = new TreeMap<>();
        totals.forEach((stock, total) -> buckets.put(stock, new Buckets(total.inspection(), total.blocked())));
        List<HeldStock> result = new ArrayList<>();
        for (Wanted line : wanted.values()) {
            Held earlier = held.get(line.holder());
            BigDecimal before = earlier == null ? BigDecimal.ZERO : earlier.quantity();
            StockBalances.Totals total = totals.get(line.stock());
            Buckets bucket = buckets.get(line.stock());
            // What is free for this holder: on hand, less what is reserved or held by anyone else.
            BigDecimal free = total.onHand().subtract(total.reserved()).subtract(bucket.inspection)
                    .subtract(bucket.blocked).add(before).max(BigDecimal.ZERO);
            BigDecimal granted = line.quantity().min(free);
            if (granted.compareTo(line.quantity()) < 0 && !request.partial()) {
                throw new StockCommandRefusedException(Reason.NOT_ENOUGH_STOCK, "Not enough free stock of "
                        + line.product().getCode() + " to hold: " + plain(line.quantity()) + " wanted, "
                        + plain(free) + " free.");
            }
            if (earlier != null) {
                bucket.add(earlier.state(), before.negate());
            }
            bucket.add(request.state(), granted);
            HoldState after = granted.signum() == 0 ? null : request.state();
            if (earlier == null ? after != null
                    : earlier.state() != after || earlier.quantity().compareTo(granted) != 0) {
                store(organization, line.holder(), request.state(), line.stock(), granted, now);
                change(caller, line.holder(), line.stock(), earlier, after, granted, "HOLD", reference, note, null, now);
            }
            result.add(new HeldStock(line.holder(), request.state(), line.stock().productId(),
                    line.stock().warehouseId(), line.quantity(), granted));
        }
        buckets.forEach((stock, bucket) -> {
            StockBalances.Totals total = totals.get(stock);
            if (bucket.inspection.compareTo(total.inspection()) != 0 || bucket.blocked.compareTo(total.blocked()) != 0) {
                balances.setHeld(stock, bucket.inspection, bucket.blocked, now);
            }
        });
        audit.record(caller, "inventory.stock.held", "inventory-warehouse:" + request.warehouseId(),
                request.state().name().toLowerCase() + ", " + result.size()
                        + (result.size() == 1 ? " holder" : " holders"));
        return result;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void release(AuthenticatedUser caller, Collection<String> holders, String note) {
        UUID organization = caller.organizationId();
        String reason = Texts.optional(note);
        if (reason != null && reason.length() > 500) {
            throw refused("The note can have at most 500 characters.");
        }
        Map<String, Held> held = held(organization, new TreeSet<>(holders));
        if (held.isEmpty()) {
            return;
        }
        Instant now = now();
        Map<StockIdentity, StockBalances.Totals> totals = lock(held.values().stream().map(Held::stock).toList(), now);
        // Read again under the lock; a hold's stock never changes, only its state and quantity.
        held = held(organization, held.keySet());
        Map<StockIdentity, Buckets> buckets = new TreeMap<>();
        totals.forEach((stock, total) -> buckets.put(stock, new Buckets(total.inspection(), total.blocked())));
        for (Held hold : held.values()) {
            buckets.get(hold.stock()).add(hold.state(), hold.quantity().negate());
            delete(organization, hold.holder());
            change(caller, hold.holder(), hold.stock(), hold, null, BigDecimal.ZERO, "RELEASE", null, reason, null, now);
        }
        buckets.forEach((stock, bucket) -> balances.setHeld(stock, bucket.inspection.max(BigDecimal.ZERO),
                bucket.blocked.max(BigDecimal.ZERO), now));
        audit.record(caller, "inventory.stock.hold-released", "inventory-holds",
                held.size() + (held.size() == 1 ? " holder" : " holders"));
    }

    @Override
    @Transactional(readOnly = true)
    public List<HeldStock> holds(AuthenticatedUser caller, Collection<String> holders) {
        return held(caller.organizationId(), new TreeSet<>(holders)).values().stream()
                .map(held -> new HeldStock(held.holder(), held.state(), held.stock().productId(),
                        held.stock().warehouseId(), held.quantity(), held.quantity()))
                .toList();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public IssuedStock scrap(AuthenticatedUser caller, StockScrap scrap) {
        UUID organization = caller.organizationId();
        if (scrap.key() == null || !StockCommandService.KEY.matcher(scrap.key()).matches()) {
            throw new IllegalArgumentException("Not a valid stock command key: " + scrap.key());
        }
        requireLines(scrap.lines());
        List<Object> parts = new ArrayList<>(List.of("held-issue", String.valueOf(scrap.warehouseId()),
                String.valueOf(Texts.optional(scrap.reference())), String.valueOf(Texts.optional(scrap.note()))));
        Set<String> names = new HashSet<>();
        for (HeldIssueLine line : scrap.lines()) {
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
            Optional<UUID> earlier = log.claim(caller, scrap.key(), StockCommandService.hash(parts.toArray()));
            UUID id = earlier.orElseGet(() -> post(caller, scrap));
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

    /** Lowers the holds, then posts the issue, so the posting may take the stock they held. */
    private UUID post(AuthenticatedUser caller, StockScrap scrap) {
        UUID organization = caller.organizationId();
        Instant now = now();
        Map<String, Held> held = held(organization, scrap.lines().stream().map(HeldIssueLine::holder).toList());
        Map<String, BigDecimal> taken = new LinkedHashMap<>();
        List<NewStockLine> stockLines = new ArrayList<>();
        int number = 0;
        for (HeldIssueLine line : scrap.lines()) {
            String prefix = "Line " + ++number + ": ";
            Held hold = held.get(line.holder());
            if (hold == null) {
                throw refused(prefix + "nothing is held for " + line.holder() + ".");
            }
            if (!hold.stock().warehouseId().equals(scrap.warehouseId())) {
                throw refused(prefix + line.holder() + " holds stock in another warehouse.");
            }
            if (line.quantity() == null || line.quantity().signum() <= 0) {
                throw refused(prefix + "the quantity must be above zero.");
            }
            taken.put(line.holder(), convert(organization, prefix, hold.stock().productId(), line.unitId(),
                    line.quantity()).baseQuantity());
            stockLines.add(new NewStockLine(hold.stock().productId(), line.unitId(), line.quantity(), null));
        }
        // The document is written first so the history can name it; it changes no stock until posted.
        StockDocument draft = posting.createDraft(caller, new NewStockDocument(StockDocumentType.ISSUE,
                scrap.warehouseId(), Texts.optional(scrap.reference()), Texts.optional(scrap.note()), stockLines),
                true);
        Map<StockIdentity, StockBalances.Totals> totals = lock(held.values().stream().map(Held::stock).toList(), now);
        // Read again under the lock: another transaction may have changed them meanwhile.
        Map<String, Held> current = held(organization, taken.keySet());
        Map<StockIdentity, Buckets> buckets = new TreeMap<>();
        totals.forEach((stock, total) -> buckets.put(stock, new Buckets(total.inspection(), total.blocked())));
        number = 0;
        for (Map.Entry<String, BigDecimal> entry : taken.entrySet()) {
            number++;
            Held hold = current.get(entry.getKey());
            BigDecimal has = hold == null ? BigDecimal.ZERO : hold.quantity();
            if (hold == null || entry.getValue().compareTo(has) > 0) {
                throw refused("Line " + number + ": only " + plain(has) + " are held for " + entry.getKey() + ".");
            }
            BigDecimal rest = has.subtract(entry.getValue());
            if (rest.signum() == 0) {
                delete(organization, entry.getKey());
            } else {
                store(organization, entry.getKey(), hold.state(), hold.stock(), rest, now);
            }
            buckets.get(hold.stock()).add(hold.state(), entry.getValue().negate());
            change(caller, entry.getKey(), hold.stock(), hold, rest.signum() == 0 ? null : hold.state(), rest,
                    "SCRAP", Texts.optional(scrap.reference()), Texts.optional(scrap.note()), draft.getId(), now);
        }
        buckets.forEach((stock, bucket) -> balances.setHeld(stock, bucket.inspection, bucket.blocked, now));
        UUID posted = posting.post(caller, draft.getId()).getId();
        log.complete(caller, scrap.key(), posted);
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
                select holder, state, product_id, warehouse_id, quantity from inventory_stock_holds
                where organization_id = :organization and holder in (:holders)""")
                .param("organization", organization)
                .param("holders", List.copyOf(holders))
                .query((row, index) -> new Held(row.getString("holder"), HoldState.valueOf(row.getString("state")),
                        new StockIdentity(organization, row.getObject("product_id", UUID.class),
                                row.getObject("warehouse_id", UUID.class), null),
                        row.getBigDecimal("quantity")))
                .list()
                .forEach(hold -> found.put(hold.holder(), hold));
        return found;
    }

    private void store(UUID organization, String holder, HoldState state, StockIdentity stock, BigDecimal quantity,
            Instant now) {
        if (quantity.signum() == 0) {
            delete(organization, holder);
            return;
        }
        jdbc.sql("""
                insert into inventory_stock_holds
                    (id, organization_id, holder, state, product_id, warehouse_id, location_id, quantity,
                     created_at, updated_at)
                values (:id, :organization, :holder, :state, :product, :warehouse, null, :quantity, :now, :now)
                on conflict on constraint uq_inventory_stock_holds_holder
                do update set state = excluded.state, quantity = excluded.quantity, updated_at = excluded.updated_at""")
                .param("id", UUID.randomUUID())
                .param("organization", organization)
                .param("holder", holder)
                .param("state", state.name())
                .param("product", stock.productId())
                .param("warehouse", stock.warehouseId())
                .param("quantity", quantity)
                .param("now", Timestamp.from(now))
                .update();
    }

    private void delete(UUID organization, String holder) {
        jdbc.sql("delete from inventory_stock_holds where organization_id = :organization and holder = :holder")
                .param("organization", organization)
                .param("holder", holder)
                .update();
    }

    /** One row of the hold history. */
    private void change(AuthenticatedUser caller, String holder, StockIdentity stock, Held before, HoldState after,
            BigDecimal quantityAfter, String action, String reference, String note, UUID documentId, Instant now) {
        jdbc.sql("""
                insert into inventory_stock_hold_changes
                    (id, organization_id, holder, product_id, warehouse_id, state_before, state_after,
                     quantity_before, quantity_after, action, reference, note, stock_document_id, created_at,
                     created_by)
                values (:id, :organization, :holder, :product, :warehouse, :stateBefore, :stateAfter,
                        :quantityBefore, :quantityAfter, :action, :reference, :note, :document, :now, :by)""")
                .param("id", UUID.randomUUID())
                .param("organization", caller.organizationId())
                .param("holder", holder)
                .param("product", stock.productId())
                .param("warehouse", stock.warehouseId())
                .param("stateBefore", before == null ? null : before.state().name())
                .param("stateAfter", after == null ? null : after.name())
                .param("quantityBefore", before == null ? BigDecimal.ZERO : before.quantity())
                .param("quantityAfter", quantityAfter)
                .param("action", action)
                .param("reference", reference)
                .param("note", note)
                .param("document", documentId)
                .param("now", Timestamp.from(now))
                .param("by", caller.id())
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
            throw new IllegalArgumentException(prefix + "not a valid holder: " + holder);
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

    private record Held(String holder, HoldState state, StockIdentity stock, BigDecimal quantity) {
    }

    /** Running held totals of one stock while a request is applied. */
    private static final class Buckets {

        private BigDecimal inspection;
        private BigDecimal blocked;

        Buckets(BigDecimal inspection, BigDecimal blocked) {
            this.inspection = inspection;
            this.blocked = blocked;
        }

        void add(HoldState state, BigDecimal quantity) {
            if (state == HoldState.INSPECTION) {
                inspection = inspection.add(quantity);
            } else {
                blocked = blocked.add(quantity);
            }
        }
    }
}
