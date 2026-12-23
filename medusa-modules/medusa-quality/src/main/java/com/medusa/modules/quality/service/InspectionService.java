package com.medusa.modules.quality.service;

import com.medusa.contracts.audit.AuditRecorder;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.inventory.api.HeldIssueLine;
import com.medusa.modules.inventory.api.HoldLine;
import com.medusa.modules.inventory.api.HoldState;
import com.medusa.modules.inventory.api.ProductLookup;
import com.medusa.modules.inventory.api.ProductSummary;
import com.medusa.modules.inventory.api.ProductUnitSummary;
import com.medusa.modules.inventory.api.StockCommandRefusedException;
import com.medusa.modules.inventory.api.StockHoldRequest;
import com.medusa.modules.inventory.api.StockHolds;
import com.medusa.modules.inventory.api.StockScrap;
import com.medusa.modules.quality.QualityModule;
import com.medusa.modules.quality.domain.DecisionAction;
import com.medusa.modules.quality.domain.InspectionStatus;
import com.medusa.modules.quality.domain.Stage;
import com.medusa.modules.quality.dto.DecisionLineRequest;
import com.medusa.modules.quality.dto.DecisionRequest;
import com.medusa.modules.quality.dto.DecisionResponse;
import com.medusa.modules.quality.dto.InspectionLineResponse;
import com.medusa.modules.quality.dto.InspectionListItem;
import com.medusa.modules.quality.dto.InspectionResponse;
import com.medusa.modules.quality.dto.PageResponse;
import com.medusa.modules.quality.dto.ProductReference;
import com.medusa.modules.quality.dto.UnitReference;
import com.medusa.modules.quality.dto.WarehouseReference;
import com.medusa.modules.quality.entity.Inspection;
import com.medusa.modules.quality.entity.InspectionDecision;
import com.medusa.modules.quality.entity.InspectionLine;
import com.medusa.modules.quality.repository.DecisionRequests;
import com.medusa.modules.quality.repository.InspectionDecisionRepository;
import com.medusa.modules.quality.repository.InspectionLineRepository;
import com.medusa.modules.quality.repository.InspectionRepository;
import com.medusa.modules.quality.repository.QualityNumberSequences;
import com.medusa.modules.warehouse.api.WarehouseLookup;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Inspections of goods held back from use (decision 45). The goods stay in Inventory, held for each
 * line: as INSPECTION while they wait, as BLOCKED once blocked. A decision releases, blocks or scraps
 * them, changing the holds in the same transaction.
 */
@Service
public class InspectionService {

    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9._:-]{8,100}");

    private final InspectionRepository inspections;
    private final InspectionLineRepository lines;
    private final InspectionDecisionRepository decisions;
    private final QualityNumberSequences numbers;
    private final DecisionRequests requests;
    private final StockHolds holds;
    private final ProductLookup products;
    private final WarehouseLookup warehouses;
    private final AuditRecorder audit;
    private final Clock clock;

    InspectionService(InspectionRepository inspections, InspectionLineRepository lines,
            InspectionDecisionRepository decisions, QualityNumberSequences numbers, DecisionRequests requests,
            StockHolds holds, ProductLookup products, WarehouseLookup warehouses, AuditRecorder audit, Clock clock) {
        this.inspections = inspections;
        this.lines = lines;
        this.decisions = decisions;
        this.numbers = numbers;
        this.requests = requests;
        this.holds = holds;
        this.products = products;
        this.warehouses = warehouses;
        this.audit = audit;
        this.clock = clock;
    }

    /** Goods that arrived and must wait for inspection, in each product's base unit. */
    public record Arrival(String source, UUID sourceId, String reference, String note, UUID warehouseId,
            List<Arrived> lines) {
    }

    public record Arrived(UUID sourceLineId, UUID productId, UUID unitId, BigDecimal quantity) {
    }

    /**
     * Opens an inspection and holds its goods for it, inside the caller's transaction. Asked again for
     * the same source, it changes nothing and returns the first inspection. The source module has
     * checked the caller's permissions.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Inspection open(AuthenticatedUser caller, Arrival arrival) {
        UUID organizationId = caller.organizationId();
        Optional<Inspection> earlier = inspections.findByOrganizationIdAndSourceAndSourceId(organizationId,
                arrival.source(), arrival.sourceId());
        if (earlier.isPresent()) {
            return earlier.get();
        }
        Instant now = now();
        Inspection inspection = inspections.saveAndFlush(new Inspection(organizationId,
                numbers.next(organizationId, "QI"), arrival.source(), arrival.sourceId(), arrival.reference(),
                arrival.note(), arrival.warehouseId(), caller.id(), now));
        List<InspectionLine> made = new ArrayList<>();
        for (Arrived arrived : arrival.lines()) {
            made.add(new InspectionLine(organizationId, inspection.getId(), made.size() + 1, arrived.sourceLineId(),
                    arrived.productId(), arrived.unitId(), arrived.quantity()));
        }
        List<HoldLine> held = lines(lines.saveAllAndFlush(made), Stage.WAITING);
        inventory(() -> holds.hold(caller, new StockHoldRequest(arrival.warehouseId(), HoldState.INSPECTION, false,
                inspection.getNumber(), "Waiting for inspection of " + arrival.reference(), held)));
        audit.record(caller, "quality.inspection.opened", target(inspection),
                inspection.getNumber() + " for " + arrival.reference());
        return inspection;
    }

    /** Searches the number and the source's number. Each filter is left out when null. */
    @PreAuthorize("hasAuthority('" + QualityModule.INSPECTION_READ + "')")
    @Transactional(readOnly = true)
    public PageResponse<InspectionListItem> list(AuthenticatedUser caller, int page, int size, String search,
            InspectionStatus status, UUID warehouseId, Sort sort) {
        UUID organizationId = caller.organizationId();
        Page<Inspection> found = inspections.search(organizationId, status, warehouseId, containing(search),
                PageRequest.of(page, size, sort));
        Map<UUID, List<InspectionLine>> byInspection = found.isEmpty() ? Map.of()
                : lines.findByInspectionIdInOrderByLineNumber(found.map(Inspection::getId).toList()).stream()
                        .collect(Collectors.groupingBy(InspectionLine::getInspectionId));
        Map<UUID, WarehouseReference> known = new HashMap<>();
        return PageResponse.from(found, inspection -> {
            List<InspectionLine> its = byInspection.getOrDefault(inspection.getId(), List.of());
            return new InspectionListItem(inspection.getId(), inspection.getNumber(), inspection.getStatus(),
                    inspection.getSource(), inspection.getSourceReference(),
                    known.computeIfAbsent(inspection.getWarehouseId(), id -> warehouse(organizationId, id)),
                    its.size(), sum(its, InspectionLine::waiting), sum(its, InspectionLine::getBlocked),
                    inspection.getCreatedAt(), inspection.getUpdatedAt());
        });
    }

    @PreAuthorize("hasAuthority('" + QualityModule.INSPECTION_READ + "')")
    @Transactional(readOnly = true)
    public InspectionResponse get(AuthenticatedUser caller, UUID id) {
        return response(caller, inspections.findByIdAndOrganizationId(id, caller.organizationId())
                .orElseThrow(InspectionService::notFound));
    }

    /**
     * Makes the decisions and changes the holds in Inventory, all in one transaction. Sent again with
     * the same key and content, it decides nothing and returns the inspection as it is now.
     */
    @PreAuthorize("hasAuthority('" + QualityModule.INSPECTION_DECIDE + "')")
    @Transactional
    public InspectionResponse decide(AuthenticatedUser caller, UUID id, String key, DecisionRequest request) {
        // Checked here and not by an annotation on the header, which would turn off the per-field
        // errors of the request body.
        if (!KEY.matcher(key).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "The Idempotency-Key must be 8 to 100 letters, digits, dots, colons, dashes or underscores.");
        }
        UUID organizationId = caller.organizationId();
        Inspection locked = inspections.lockByIdAndOrganizationId(id, organizationId)
                .orElseThrow(InspectionService::notFound);
        Instant now = now();
        String note = optional(request.note());
        if (!requests.claim(caller, key, hash(id, request.lines(), note), id, now)) {
            return response(caller, locked);
        }
        List<InspectionLine> its = lines.findByInspectionIdOrderByLineNumber(id);
        Map<UUID, InspectionLine> byId = its.stream()
                .collect(Collectors.toMap(InspectionLine::getId, Function.identity()));
        Map<UUID, ProductSummary> known = products.findAll(organizationId,
                its.stream().map(InspectionLine::getProductId).distinct().toList()).stream()
                .collect(Collectors.toMap(ProductSummary::id, Function.identity()));
        check(request.lines(), byId, known, note);

        String reference = locked.getNumber();
        UUID warehouse = locked.getWarehouseId();
        List<HeldIssueLine> scrapped = new ArrayList<>();
        Map<UUID, InspectionLine> changed = new LinkedHashMap<>();
        for (DecisionLineRequest decision : request.lines()) {
            InspectionLine line = byId.get(decision.lineId());
            if (decision.action() == DecisionAction.SCRAP) {
                scrapped.add(new HeldIssueLine(holder(line, decision.from()), line.getUnitId(), decision.quantity()));
            }
            line.decide(decision.from(), decision.action(), decision.quantity());
            changed.put(line.getId(), line);
        }
        UUID document = scrapped.isEmpty() ? null : inventory(() -> holds.scrap(caller, new StockScrap(
                "quality.scrap:" + UUID.randomUUID(), warehouse, reference,
                "Scrapped after inspection: " + note, scrapped))).documentId();
        // Waiting goods first: what leaves them is free for the blocked holds that follow.
        inventory(() -> holds.hold(caller, new StockHoldRequest(warehouse, HoldState.INSPECTION,
                false, reference, note, lines(changed.values(), Stage.WAITING))));
        inventory(() -> holds.hold(caller, new StockHoldRequest(warehouse, HoldState.BLOCKED,
                false, reference, note, lines(changed.values(), Stage.BLOCKED))));

        List<InspectionDecision> made = request.lines().stream()
                .map(decision -> new InspectionDecision(byId.get(decision.lineId()), organizationId, decision.from(),
                        decision.action(), decision.quantity(), note,
                        decision.action() == DecisionAction.SCRAP ? document : null, caller.id(), now))
                .toList();
        decisions.saveAllAndFlush(made);
        lines.saveAllAndFlush(its);
        locked.settle(its.stream().anyMatch(line -> line.waiting().signum() > 0),
                its.stream().anyMatch(line -> line.getBlocked().signum() > 0), now);
        Inspection inspection = inspections.saveAndFlush(locked);
        audit.record(caller, "quality.inspection.decided", target(inspection), inspection.getNumber() + ": "
                + made.size() + (made.size() == 1 ? " decision" : " decisions"));
        return response(caller, inspection);
    }

    /** Each line, stage and action once, enough goods in the stage, a unit's decimals, and a note to block or scrap. */
    private static void check(List<DecisionLineRequest> asked, Map<UUID, InspectionLine> byId,
            Map<UUID, ProductSummary> known, String note) {
        Map<String, Boolean> seen = new HashMap<>();
        Map<String, BigDecimal> taken = new HashMap<>();
        for (int index = 0; index < asked.size(); index++) {
            DecisionLineRequest decision = asked.get(index);
            String where = "Decision " + (index + 1) + ": ";
            InspectionLine line = byId.get(decision.lineId());
            if (line == null) {
                throw refused(where + "the line is not part of this inspection.");
            }
            if (seen.put(line.getId() + "/" + decision.from() + "/" + decision.action(), true) != null) {
                throw refused(where + "line " + line.getLineNumber() + " is named twice for the same decision.");
            }
            if (decision.from() == Stage.BLOCKED && decision.action() == DecisionAction.BLOCK) {
                throw refused(where + "these goods are blocked already.");
            }
            if (decision.action() != DecisionAction.RELEASE && note == null) {
                throw refused("Say why the goods are blocked or scrapped.");
            }
            BigDecimal there = line.in(decision.from())
                    .subtract(taken.getOrDefault(line.getId() + "/" + decision.from(), BigDecimal.ZERO));
            taken.merge(line.getId() + "/" + decision.from(), decision.quantity(), BigDecimal::add);
            if (decision.quantity().compareTo(there) > 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, where + "line " + line.getLineNumber()
                        + " has " + plain(there) + " " + stage(decision.from()) + ", not " + plain(decision.quantity())
                        + ". Reload the inspection.");
            }
            Optional<ProductUnitSummary> unit = Optional.ofNullable(known.get(line.getProductId()))
                    .flatMap(product -> product.unit(line.getUnitId()));
            if (unit.isPresent() && decision.quantity().stripTrailingZeros().scale() > unit.get().decimalPlaces()) {
                throw refused(where + "a quantity in " + unit.get().code() + " may have at most "
                        + unit.get().decimalPlaces() + " decimals.");
            }
        }
    }

    private static List<HoldLine> lines(Collection<InspectionLine> its, Stage stage) {
        return its.stream()
                .map(line -> new HoldLine(holder(line, stage), line.getProductId(), line.getUnitId(), line.in(stage)))
                .toList();
    }

    private static String holder(InspectionLine line, Stage stage) {
        return stage == Stage.WAITING ? line.waitingHolder() : line.blockedHolder();
    }

    /** Runs a stock command; a refusal changes nothing and is shown to the caller. */
    private static <T> T inventory(java.util.function.Supplier<T> command) {
        try {
            return command.get();
        } catch (StockCommandRefusedException e) {
            throw new ResponseStatusException(e.reason() == StockCommandRefusedException.Reason.KEY_REUSED
                    ? HttpStatus.CONFLICT : HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
        }
    }

    private InspectionResponse response(AuthenticatedUser caller, Inspection inspection) {
        UUID organizationId = caller.organizationId();
        List<InspectionLine> its = lines.findByInspectionIdOrderByLineNumber(inspection.getId());
        Map<UUID, ProductSummary> known = products.findAll(organizationId,
                its.stream().map(InspectionLine::getProductId).distinct().toList()).stream()
                .collect(Collectors.toMap(ProductSummary::id, Function.identity()));
        List<InspectionLineResponse> shown = its.stream()
                .sorted(Comparator.comparingInt(InspectionLine::getLineNumber))
                .map(line -> new InspectionLineResponse(line.getId(), line.getLineNumber(),
                        product(known, line.getProductId()), unit(known, line.getProductId(), line.getUnitId()),
                        line.getQuantity(), line.waiting(), line.getBlocked(), line.getReleased(),
                        line.getScrapped()))
                .toList();
        List<DecisionResponse> made = decisions.findByInspectionIdOrderByDecidedAtAscIdAsc(inspection.getId()).stream()
                .map(decision -> new DecisionResponse(decision.getId(), decision.getLineId(), decision.getFrom(),
                        decision.getAction(), decision.getQuantity(), decision.getNote(),
                        decision.getStockDocumentId(), decision.getDecidedAt(), decision.getDecidedBy()))
                .toList();
        return new InspectionResponse(inspection.getId(), inspection.getNumber(), inspection.getStatus(),
                inspection.getSource(), inspection.getSourceId(), inspection.getSourceReference(),
                inspection.getSourceNote(), warehouse(organizationId, inspection.getWarehouseId()),
                inspection.getCreatedAt(), inspection.getCreatedBy(), inspection.getUpdatedAt(),
                inspection.getFinishedAt(), inspection.getVersion(), shown, made);
    }

    private WarehouseReference warehouse(UUID organizationId, UUID id) {
        return warehouses.find(organizationId, id)
                .map(found -> new WarehouseReference(id, found.code(), found.name(), found.active()))
                .orElse(new WarehouseReference(id, null, null, false));
    }

    private static ProductReference product(Map<UUID, ProductSummary> known, UUID id) {
        ProductSummary product = known.get(id);
        return product == null ? new ProductReference(id, null, null, false)
                : new ProductReference(id, product.code(), product.name(), product.active());
    }

    private static UnitReference unit(Map<UUID, ProductSummary> known, UUID productId, UUID unitId) {
        return Optional.ofNullable(known.get(productId)).flatMap(product -> product.unit(unitId))
                .map(unit -> new UnitReference(unitId, unit.code(), unit.name()))
                .orElse(new UnitReference(unitId, null, null));
    }

    private static BigDecimal sum(List<InspectionLine> its, Function<InspectionLine, BigDecimal> part) {
        return its.stream().map(part).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static String hash(UUID id, List<DecisionLineRequest> asked, String note) {
        StringBuilder content = new StringBuilder(id.toString()).append('|').append(note);
        for (DecisionLineRequest decision : asked) {
            content.append('|').append(decision.lineId()).append(',').append(decision.from()).append(',')
                    .append(decision.action()).append(',').append(plain(decision.quantity()));
        }
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(content.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String plain(BigDecimal quantity) {
        return quantity.stripTrailingZeros().toPlainString();
    }

    private static String stage(Stage stage) {
        return stage == Stage.WAITING ? "waiting" : "blocked";
    }

    private static String optional(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }

    private static String containing(String search) {
        String escaped = search.strip().toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + escaped + "%";
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static String target(Inspection inspection) {
        return "quality-inspection:" + inspection.getId();
    }

    private static ResponseStatusException refused(String message) {
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, message);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no such inspection.");
    }
}
