package com.medusa.modules.inventory.service;

import com.medusa.contracts.audit.AuditRecorder;
import com.medusa.contracts.organization.OrganizationCalendar;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.inventory.domain.NewStockDocument;
import com.medusa.modules.inventory.domain.NewStockLine;
import com.medusa.modules.inventory.domain.Quantities;
import com.medusa.modules.inventory.domain.QuantityNotAllowedException;
import com.medusa.modules.inventory.domain.ReverseStockLine;
import com.medusa.modules.inventory.domain.StockDirection;
import com.medusa.modules.inventory.domain.StockDocumentStatus;
import com.medusa.modules.inventory.domain.StockDocumentType;
import com.medusa.modules.inventory.entity.Product;
import com.medusa.modules.inventory.entity.ProductUnit;
import com.medusa.modules.inventory.entity.StockDocument;
import com.medusa.modules.inventory.entity.StockDocumentLine;
import com.medusa.modules.inventory.entity.StockMovement;
import com.medusa.modules.inventory.entity.UnitOfMeasure;
import com.medusa.modules.inventory.repository.ProductRepository;
import com.medusa.modules.inventory.repository.QuantityById;
import com.medusa.modules.inventory.repository.StockDocumentLineRepository;
import com.medusa.modules.inventory.repository.StockDocumentRepository;
import com.medusa.modules.inventory.repository.StockMovementRepository;
import com.medusa.modules.inventory.repository.UnitOfMeasureRepository;
import com.medusa.modules.warehouse.api.WarehouseLookup;
import com.medusa.modules.warehouse.api.WarehouseNotUsableException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The only way stock changes (decision 28). A document is created as a draft, then posted or
 * cancelled. Posting writes the document, one ledger movement per line and the balances in one
 * transaction: either all of it happens or none of it.
 *
 * <p>Permission checks and idempotency belong to the caller, {@link StockCommandService}.
 */
@Service
public class StockPostingService {

    private final StockDocumentRepository documents;
    private final StockDocumentLineRepository lines;
    private final StockMovementRepository movements;
    private final StockBalances balances;
    private final ProductRepository products;
    private final UnitOfMeasureRepository units;
    private final WarehouseLookup warehouses;
    private final OrganizationCalendar calendar;
    private final AuditRecorder audit;
    private final Clock clock;

    StockPostingService(
            StockDocumentRepository documents,
            StockDocumentLineRepository lines,
            StockMovementRepository movements,
            StockBalances balances,
            ProductRepository products,
            UnitOfMeasureRepository units,
            WarehouseLookup warehouses,
            OrganizationCalendar calendar,
            AuditRecorder audit,
            Clock clock) {
        this.documents = documents;
        this.lines = lines;
        this.movements = movements;
        this.balances = balances;
        this.products = products;
        this.units = units;
        this.warehouses = warehouses;
        this.calendar = calendar;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * Checks everything a posting would check except stock levels, converts each quantity to the
     * product's base unit and saves the draft.
     */
    @Transactional
    public StockDocument createDraft(AuthenticatedUser caller, NewStockDocument request) {
        return createDraft(caller, request, false);
    }

    /** As {@link #createDraft(AuthenticatedUser, NewStockDocument)}; {@code madeByModule} for the published API. */
    @Transactional
    public StockDocument createDraft(AuthenticatedUser caller, NewStockDocument request, boolean madeByModule) {
        UUID organization = caller.organizationId();
        if (request.lines() == null || request.lines().isEmpty()) {
            throw unusable("A stock document needs at least one line.");
        }
        if (request.lines().size() > NewStockDocument.MAX_LINES) {
            throw unusable("A stock document can have at most " + NewStockDocument.MAX_LINES + " lines.");
        }
        if (request.type() == StockDocumentType.REVERSAL) {
            throw new IllegalArgumentException("A reversal is made only from the document it reverses");
        }
        requireActiveWarehouse(organization, request.warehouseId());
        StockDocument created = new StockDocument(organization, caller.id(), request.type(),
                request.warehouseId(), Texts.optional(request.reference()), Texts.optional(request.note()));
        if (madeByModule) {
            created.madeByModule();
        }
        StockDocument document = documents.saveAndFlush(created);
        int number = 0;
        for (NewStockLine line : request.lines()) {
            number++;
            lines.save(checkedLine(organization, document, number, line));
        }
        lines.flush();
        audit.record(caller, "inventory.stock-document.created", target(document),
                document.getType() + ", " + number + (number == 1 ? " line" : " lines"));
        return document;
    }

    /**
     * Posts a draft: the posting date is today in the organization's time zone. Refused, changing
     * nothing, when the document is not a draft, its warehouse or a product is no longer active, or
     * a line would take stock below zero.
     */
    @Transactional
    public StockDocument post(AuthenticatedUser caller, UUID documentId) {
        UUID organization = caller.organizationId();
        StockDocument document = lockDraft(organization, documentId, "posted");
        requireActiveWarehouse(organization, document.getWarehouseId());
        List<StockDocumentLine> documentLines = lines.findByDocumentIdOrderByLineNumber(document.getId());
        Map<UUID, Product> productsById = new TreeMap<>();
        for (StockDocumentLine line : documentLines) {
            Product product = products.findByIdAndOrganizationId(line.getProductId(), organization).orElseThrow();
            if (!product.isActive()) {
                throw unusable("Product " + product.getCode() + " is inactive.");
            }
            productsById.put(product.getId(), product);
        }

        LocalDate postingDate = calendar.today(organization);
        // PostgreSQL keeps microseconds; the movements must carry exactly the stored value.
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        document.markPosted(postingDate, now, caller.id());
        documents.saveAndFlush(document);

        // One change per stock, in a fixed order, so an adjustment that adds and removes the same
        // product is judged by its total and concurrent postings lock rows in the same order.
        Map<StockIdentity, BigDecimal> changes = new TreeMap<>();
        for (StockDocumentLine line : documentLines) {
            movements.save(new StockMovement(document, line));
            changes.merge(new StockIdentity(organization, line.getProductId(), document.getWarehouseId(),
                    line.getLocationId()), line.signedBaseQuantity(), BigDecimal::add);
        }
        movements.flush();
        for (StockIdentity key : changes.keySet()) {
            balances.ensure(key, now);
        }
        Map<StockIdentity, StockBalances.Totals> totals = new TreeMap<>();
        for (StockIdentity key : changes.keySet()) {
            totals.put(key, balances.lockTotals(key));
        }
        changes.forEach((key, change) -> {
            StockBalances.Totals current = totals.get(key);
            BigDecimal result = current.onHand().add(change);
            if (result.signum() < 0) {
                throw unusable("Not enough stock of " + productsById.get(key.productId()).getCode()
                        + " in the warehouse to remove " + change.negate().stripTrailingZeros().toPlainString()
                        + ".");
            }
            // Reserved and held stock can leave only through StockReservationService and
            // StockHoldService, which lower the reservation or hold first (decisions 38 and 44).
            if (change.signum() < 0 && result.compareTo(current.taken()) < 0) {
                throw unusable("Not enough available stock of " + productsById.get(key.productId()).getCode()
                        + " to remove " + change.negate().stripTrailingZeros().toPlainString() + ": "
                        + current.taken().stripTrailingZeros().toPlainString() + " of "
                        + current.onHand().stripTrailingZeros().toPlainString() + " are reserved or held.");
            }
            if (result.compareTo(Quantities.LIMIT) >= 0) {
                throw unusable("The stock of " + productsById.get(key.productId()).getCode() + " would be too large.");
            }
            if (change.signum() != 0) {
                balances.set(key, result, now);
            }
        });
        audit.record(caller, "inventory.stock-document.posted", target(document),
                document.getType() + ", posting date " + postingDate);
        return document;
    }

    /** Cancels a draft. Nothing is written to the ledger. */
    @Transactional
    public StockDocument cancel(AuthenticatedUser caller, UUID documentId) {
        StockDocument document = lockDraft(caller.organizationId(), documentId, "cancelled");
        document.markCancelled(clock.instant().truncatedTo(ChronoUnit.MICROS), caller.id());
        documents.saveAndFlush(document);
        audit.record(caller, "inventory.stock-document.cancelled", target(document), null);
        return document;
    }

    /**
     * Posts a new document that undoes a posted one, wholly or in part; the original stays as it
     * is. A document may be reversed in several parts. Refused when it is not posted, is itself a
     * reversal, has less left to reverse than asked for, or when undoing it would take stock below
     * zero.
     *
     * @param parts what to reverse, or null for everything that is not reversed yet
     */
    @Transactional
    public StockDocument reverse(
            AuthenticatedUser caller, UUID documentId, String note, List<ReverseStockLine> parts) {
        UUID organization = caller.organizationId();
        StockDocument original = lock(organization, documentId);
        if (original.getStatus() != StockDocumentStatus.POSTED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only a posted document can be reversed; this document is "
                    + original.getStatus().name().toLowerCase() + ".");
        }
        if (original.getType() == StockDocumentType.REVERSAL) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A reversal cannot be reversed.");
        }
        if (original.isMadeByModule()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This document belongs to "
                    + (original.getReference() == null ? "another module's record" : original.getReference())
                    + " and is corrected there, for example with a return; it cannot be reversed here.");
        }
        List<StockDocumentLine> originalLines = lines.findByDocumentIdOrderByLineNumber(original.getId());
        // The original is locked, so no other reversal of it can change this meanwhile.
        Map<UUID, BigDecimal> reversed = lines.reversedByLine(original.getId()).stream()
                .collect(Collectors.toMap(QuantityById::getId, QuantityById::getQuantity));
        Map<StockDocumentLine, BigDecimal> left = new LinkedHashMap<>();
        for (StockDocumentLine line : originalLines) {
            BigDecimal rest = line.getBaseQuantity().subtract(reversed.getOrDefault(line.getId(), BigDecimal.ZERO));
            if (rest.signum() > 0) {
                left.put(line, rest);
            }
        }
        if (left.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This document was already reversed.");
        }
        Map<StockDocumentLine, BigDecimal> amounts = parts == null ? left
                : chosen(organization, originalLines, left, parts);
        StockDocument reversal = documents.saveAndFlush(
                StockDocument.reversalOf(original, caller.id(), Texts.optional(note)));
        amounts.forEach((line, amount) ->
                lines.save(line.reversedOn(reversal.getId(), amount, product(organization, line).getBaseUnitId())));
        lines.flush();
        audit.record(caller, "inventory.stock-document.reversed", target(original),
                (amounts.equals(left) ? "completely" : "in part") + ", by stock document " + reversal.getId());
        return post(caller, reversal.getId());
    }

    /** The amounts to reverse, checked against what is left of each line. */
    private Map<StockDocumentLine, BigDecimal> chosen(UUID organization, List<StockDocumentLine> originalLines,
            Map<StockDocumentLine, BigDecimal> left, List<ReverseStockLine> parts) {
        Map<StockDocumentLine, BigDecimal> amounts = new LinkedHashMap<>();
        for (ReverseStockLine part : parts) {
            String prefix = "Line " + part.lineNumber() + ": ";
            StockDocumentLine line = originalLines.stream()
                    .filter(candidate -> candidate.getLineNumber() == part.lineNumber()).findFirst()
                    .orElseThrow(() -> unusable(prefix + "the document has no such line."));
            UnitOfMeasure unit = units.findByIdAndOrganizationId(
                    product(organization, line).getBaseUnitId(), organization).orElseThrow();
            BigDecimal rest = left.getOrDefault(line, BigDecimal.ZERO);
            if (part.quantity().compareTo(rest) > 0) {
                throw unusable(prefix + "only " + rest.stripTrailingZeros().toPlainString() + " " + unit.getCode()
                        + " can still be reversed.");
            }
            if (part.quantity().signum() <= 0 || !Quantities.fits(part.quantity(), unit.getDecimalPlaces())) {
                throw unusable(prefix + "the quantity must be above zero, with at most " + unit.getDecimalPlaces()
                        + " decimal places.");
            }
            if (amounts.put(line, part.quantity().setScale(Quantities.SCALE)) != null) {
                throw unusable(prefix + "it is named twice.");
            }
        }
        return amounts;
    }

    private Product product(UUID organization, StockDocumentLine line) {
        return products.findByIdAndOrganizationId(line.getProductId(), organization).orElseThrow();
    }

    private StockDocument lock(UUID organization, UUID documentId) {
        return documents.lockByIdAndOrganizationId(documentId, organization)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no such stock document."));
    }

    private StockDocument lockDraft(UUID organization, UUID documentId, String action) {
        StockDocument document = lock(organization, documentId);
        if (document.getStatus() != StockDocumentStatus.DRAFT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only a draft can be " + action + "; this document is " + document.getStatus().name().toLowerCase()
                            + ".");
        }
        return document;
    }

    /** A quantity in the product's base unit, and the product. */
    record Converted(Product product, BigDecimal baseQuantity) {
    }

    /**
     * Converts a quantity of an active product to its base unit, as a document line would be.
     *
     * @param prefix starts each refusal, such as "Line 2: "
     * @throws ResponseStatusException 422 for a missing or inactive product, a unit it is not
     *     counted in or a quantity with too many decimals
     */
    Converted convert(UUID organization, String prefix, UUID productId, UUID unitId, BigDecimal quantity) {
        if (productId == null || unitId == null || quantity == null) {
            throw unusable(prefix + "product, unit and quantity are required.");
        }
        Product product = products.findByIdAndOrganizationId(productId, organization)
                .orElseThrow(() -> unusable(prefix + "the product does not exist."));
        if (!product.isActive()) {
            throw unusable(prefix + "product " + product.getCode() + " is inactive.");
        }
        UnitOfMeasure baseUnit = units.findByIdAndOrganizationId(product.getBaseUnitId(), organization).orElseThrow();
        BigDecimal factor = unitId.equals(baseUnit.getId()) ? BigDecimal.ONE : product.getUnits().stream()
                .filter(unit -> unit.getUnitId().equals(unitId))
                .map(ProductUnit::getFactor)
                .findFirst()
                .orElseThrow(() -> unusable(prefix + "product " + product.getCode() + " is not counted in this unit."));
        UnitOfMeasure entered = unitId.equals(baseUnit.getId())
                ? baseUnit
                : units.findByIdAndOrganizationId(unitId, organization).orElseThrow();
        try {
            return new Converted(product,
                    Quantities.toBase(quantity, entered.getDecimalPlaces(), factor, baseUnit.getDecimalPlaces()));
        } catch (QuantityNotAllowedException exception) {
            throw unusable(prefix + exception.getMessage());
        }
    }

    /** Refused, changing nothing, when the warehouse is missing or inactive. */
    void requireUsableWarehouse(UUID organization, UUID warehouseId) {
        requireActiveWarehouse(organization, warehouseId);
    }

    private StockDocumentLine checkedLine(UUID organization, StockDocument document, int number, NewStockLine line) {
        String prefix = "Line " + number + ": ";
        if (line.productId() == null || line.unitId() == null || line.quantity() == null) {
            throw unusable(prefix + "product, unit and quantity are required.");
        }
        Product product = products.findByIdAndOrganizationId(line.productId(), organization)
                .orElseThrow(() -> unusable(prefix + "the product does not exist."));
        if (!product.isActive()) {
            throw unusable(prefix + "product " + product.getCode() + " is inactive.");
        }
        StockDirection fixed = document.getType().fixedDirection();
        StockDirection direction = fixed != null ? fixed : line.direction();
        if (direction == null) {
            throw unusable(prefix + "an adjustment line must say whether it adds or removes stock.");
        }
        if (fixed != null && line.direction() != null && line.direction() != fixed) {
            throw unusable(prefix + "a " + document.getType().name().toLowerCase() + " line cannot "
                    + (fixed == StockDirection.IN ? "remove" : "add") + " stock.");
        }
        UnitOfMeasure baseUnit = units.findByIdAndOrganizationId(product.getBaseUnitId(), organization).orElseThrow();
        BigDecimal factor;
        if (line.unitId().equals(baseUnit.getId())) {
            factor = BigDecimal.ONE;
        } else {
            factor = product.getUnits().stream()
                    .filter(unit -> unit.getUnitId().equals(line.unitId()))
                    .map(ProductUnit::getFactor)
                    .findFirst()
                    .orElseThrow(() -> unusable(prefix + "product " + product.getCode() + " is not counted in this unit."));
        }
        UnitOfMeasure entered = line.unitId().equals(baseUnit.getId())
                ? baseUnit
                : units.findByIdAndOrganizationId(line.unitId(), organization).orElseThrow();
        BigDecimal base;
        try {
            base = Quantities.toBase(line.quantity(), entered.getDecimalPlaces(), factor, baseUnit.getDecimalPlaces());
        } catch (QuantityNotAllowedException exception) {
            throw unusable(prefix + exception.getMessage());
        }
        return new StockDocumentLine(document.getId(), organization, number, product.getId(), entered.getId(),
                line.quantity().setScale(Quantities.SCALE), base, direction);
    }

    private void requireActiveWarehouse(UUID organization, UUID warehouseId) {
        if (warehouseId == null) {
            throw unusable("A warehouse is required.");
        }
        try {
            warehouses.requireActive(organization, warehouseId);
        } catch (WarehouseNotUsableException exception) {
            throw unusable(switch (exception.reason()) {
                case NOT_FOUND -> "The warehouse does not exist.";
                case INACTIVE -> "The warehouse is inactive.";
            });
        }
    }

    private static ResponseStatusException unusable(String detail) {
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, detail);
    }

    private static String target(StockDocument document) {
        return "inventory-stock-document:" + document.getId();
    }
}
