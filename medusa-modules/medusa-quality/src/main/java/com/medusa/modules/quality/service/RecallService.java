package com.medusa.modules.quality.service;

import com.medusa.contracts.audit.AuditRecorder;
import com.medusa.contracts.module.ModuleStatus;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.inventory.api.AvailableStock;
import com.medusa.modules.inventory.api.HeldIssueLine;
import com.medusa.modules.inventory.api.HeldStock;
import com.medusa.modules.inventory.api.HoldLine;
import com.medusa.modules.inventory.api.HoldState;
import com.medusa.modules.inventory.api.ProductLookup;
import com.medusa.modules.inventory.api.ProductSummary;
import com.medusa.modules.inventory.api.StockCommandRefusedException;
import com.medusa.modules.inventory.api.StockHoldRequest;
import com.medusa.modules.inventory.api.StockHolds;
import com.medusa.modules.inventory.api.StockReservations;
import com.medusa.modules.inventory.api.StockScrap;
import com.medusa.modules.quality.QualityModule;
import com.medusa.modules.quality.domain.RecallResolution;
import com.medusa.modules.quality.domain.RecallStatus;
import com.medusa.modules.quality.dto.AffectedDispatch;
import com.medusa.modules.quality.dto.PageResponse;
import com.medusa.modules.quality.dto.ProductReference;
import com.medusa.modules.quality.dto.RecallCloseRequest;
import com.medusa.modules.quality.dto.RecallListItem;
import com.medusa.modules.quality.dto.RecallRequest;
import com.medusa.modules.quality.dto.RecallResponse;
import com.medusa.modules.quality.dto.RecallStockResponse;
import com.medusa.modules.quality.dto.UnitReference;
import com.medusa.modules.quality.dto.WarehouseReference;
import com.medusa.modules.quality.entity.Recall;
import com.medusa.modules.quality.entity.RecallStock;
import com.medusa.modules.quality.repository.QualityNumberSequences;
import com.medusa.modules.quality.repository.RecallRepository;
import com.medusa.modules.quality.repository.RecallStockRepository;
import com.medusa.modules.sales.api.DispatchHistory;
import com.medusa.modules.warehouse.api.WarehouseLookup;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Recalls of a product (decision 47). Opening one blocks the product's free stock in the warehouses
 * named; closing it releases or scraps that stock. The customers who received the product are read
 * from Sales each time a recall is shown, when Sales is there and active.
 */
@Service
public class RecallService {

    private static final String SALES = "medusa-sales";
    private static final int MOST_DISPATCHES = 500;

    private final RecallRepository recalls;
    private final RecallStockRepository stock;
    private final QualityNumberSequences numbers;
    private final StockHolds holds;
    private final StockReservations availability;
    private final ProductLookup products;
    private final WarehouseLookup warehouses;
    private final ObjectProvider<DispatchHistory> dispatches;
    private final ModuleStatus modules;
    private final AuditRecorder audit;
    private final Clock clock;

    RecallService(RecallRepository recalls, RecallStockRepository stock, QualityNumberSequences numbers,
            StockHolds holds, StockReservations availability, ProductLookup products, WarehouseLookup warehouses,
            ObjectProvider<DispatchHistory> dispatches, ModuleStatus modules, AuditRecorder audit, Clock clock) {
        this.recalls = recalls;
        this.stock = stock;
        this.numbers = numbers;
        this.holds = holds;
        this.availability = availability;
        this.products = products;
        this.warehouses = warehouses;
        this.dispatches = dispatches;
        this.modules = modules;
        this.audit = audit;
        this.clock = clock;
    }

    @PreAuthorize("hasAuthority('" + QualityModule.INSPECTION_READ + "')")
    @Transactional(readOnly = true)
    public PageResponse<RecallListItem> list(AuthenticatedUser caller, int page, int size, RecallStatus status,
            UUID productId) {
        UUID organizationId = caller.organizationId();
        Page<Recall> found = recalls.search(organizationId, status, productId,
                PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "number")));
        Map<UUID, ProductSummary> known = products.findAll(organizationId,
                found.map(Recall::getProductId).stream().distinct().toList()).stream()
                .collect(Collectors.toMap(ProductSummary::id, Function.identity()));
        return PageResponse.from(found, recall -> new RecallListItem(recall.getId(), recall.getNumber(),
                recall.getStatus(), product(known.get(recall.getProductId()), recall.getProductId()),
                recall.getDispatchedFrom(), recall.getDispatchedTo(), recall.getReason(),
                stock.findByRecallIdOrderByWarehouseId(recall.getId()).stream().map(RecallStock::getBlocked)
                        .reduce(BigDecimal.ZERO, BigDecimal::add),
                recall.getCreatedAt()));
    }

    @PreAuthorize("hasAuthority('" + QualityModule.INSPECTION_READ + "')")
    @Transactional(readOnly = true)
    public RecallResponse get(AuthenticatedUser caller, UUID id) {
        return response(caller, recalls.findByIdAndOrganizationId(id, caller.organizationId())
                .orElseThrow(RecallService::notFound));
    }

    /**
     * Blocks the product's stock that is free now in each warehouse: neither reserved nor held. Stock
     * received later is not blocked; open another recall for it.
     */
    @PreAuthorize("hasAuthority('" + QualityModule.RECALL_MANAGE + "')")
    @Transactional
    public RecallResponse open(AuthenticatedUser caller, RecallRequest request) {
        UUID organizationId = caller.organizationId();
        if (request.dispatchedFrom().isAfter(request.dispatchedTo())) {
            throw refused("The first dispatch date must not be after the last.");
        }
        ProductSummary product = products.find(organizationId, request.productId())
                .orElseThrow(() -> refused("The product does not exist."));
        List<UUID> named = List.copyOf(new LinkedHashSet<>(request.warehouseIds()));
        for (UUID warehouse : named) {
            if (warehouses.find(organizationId, warehouse).isEmpty()) {
                throw refused("A warehouse does not exist.");
            }
        }
        Recall recall = recalls.saveAndFlush(new Recall(organizationId, numbers.next(organizationId, "RC"),
                product.id(), request.dispatchedFrom(), request.dispatchedTo(), request.reason().strip(), caller.id(),
                now()));
        List<RecallStock> blocked = new ArrayList<>();
        for (UUID warehouse : named) {
            AvailableStock there = availability.availability(caller, warehouse, List.of(product.id())).stream()
                    .findFirst().orElse(null);
            BigDecimal held = BigDecimal.ZERO;
            if (there != null && there.available().signum() > 0) {
                // Asks for all on hand and takes what is free; what another user takes meanwhile is left out.
                held = inventory(() -> holds.hold(caller, new StockHoldRequest(warehouse, HoldState.BLOCKED, true,
                        recall.getNumber(), "Recall: " + recall.getReason(), List.of(new HoldLine(
                                recall.holder(warehouse), product.id(), product.baseUnitId(), there.onHand())))))
                        .getFirst().held();
            }
            blocked.add(new RecallStock(organizationId, recall.getId(), warehouse, held));
        }
        stock.saveAllAndFlush(blocked);
        audit.record(caller, "quality.recall.opened", target(recall), recall.getNumber() + " of " + product.code());
        return response(caller, recall);
    }

    /** Releases or scraps what the recall blocked. Closing a closed recall changes nothing and returns it. */
    @PreAuthorize("hasAuthority('" + QualityModule.RECALL_MANAGE + "')")
    @Transactional
    public RecallResponse close(AuthenticatedUser caller, UUID id, RecallCloseRequest request) {
        UUID organizationId = caller.organizationId();
        Recall recall = recalls.lockByIdAndOrganizationId(id, organizationId).orElseThrow(RecallService::notFound);
        if (recall.getStatus() == RecallStatus.CLOSED) {
            return response(caller, recall);
        }
        String note = request.note() == null || request.note().isBlank() ? null : request.note().strip();
        if (request.resolution() == RecallResolution.SCRAP && note == null) {
            throw refused("Say why the recalled stock is scrapped.");
        }
        List<RecallStock> rows = stock.findByRecallIdOrderByWarehouseId(recall.getId());
        List<String> holders = rows.stream().map(row -> recall.holder(row.getWarehouseId())).toList();
        if (request.resolution() == RecallResolution.RELEASE) {
            holds.release(caller, holders, note == null ? "Recall " + recall.getNumber() + " closed" : note);
            rows.forEach(RecallStock::released);
        } else {
            Map<String, HeldStock> held = holds.holds(caller, holders).stream()
                    .collect(Collectors.toMap(HeldStock::holder, Function.identity()));
            UUID base = products.find(organizationId, recall.getProductId()).orElseThrow().baseUnitId();
            for (RecallStock row : rows) {
                HeldStock there = held.get(recall.holder(row.getWarehouseId()));
                if (there == null || there.held().signum() == 0) {
                    row.scrapped(null);
                    continue;
                }
                UUID document = inventory(() -> holds.scrap(caller, new StockScrap(
                        "quality.recall-scrap:" + recall.getId() + ":" + row.getWarehouseId(), row.getWarehouseId(),
                        recall.getNumber(), "Recall: " + note,
                        List.of(new HeldIssueLine(there.holder(), base, there.held()))))).documentId();
                row.scrapped(document);
            }
        }
        stock.saveAllAndFlush(rows);
        recall.close(request.resolution(), note, caller.id(), now());
        Recall closed = recalls.saveAndFlush(recall);
        audit.record(caller, "quality.recall.closed", target(closed),
                closed.getNumber() + ": " + request.resolution().name().toLowerCase(java.util.Locale.ROOT));
        return response(caller, closed);
    }

    private RecallResponse response(AuthenticatedUser caller, Recall recall) {
        UUID organizationId = caller.organizationId();
        ProductSummary product = products.find(organizationId, recall.getProductId()).orElse(null);
        UnitReference unit = product == null ? null : product.unit(product.baseUnitId())
                .map(found -> new UnitReference(found.unitId(), found.code(), found.name())).orElse(null);
        List<RecallStockResponse> blocked = stock.findByRecallIdOrderByWarehouseId(recall.getId()).stream()
                .map(row -> new RecallStockResponse(warehouse(organizationId, row.getWarehouseId()), row.getBlocked(),
                        row.getReleased(), row.getScrapped(), row.getStockDocumentId()))
                .toList();
        DispatchHistory history = modules.isActive(SALES) ? dispatches.getIfAvailable() : null;
        List<AffectedDispatch> sent = history == null ? List.of()
                : history.dispatched(organizationId, recall.getProductId(), recall.getDispatchedFrom(),
                        recall.getDispatchedTo(), MOST_DISPATCHES).stream()
                        .map(goods -> new AffectedDispatch(goods.dispatchId(), goods.dispatchNumber(),
                                goods.postingDate(), goods.salesOrderId(), goods.salesOrderNumber(), goods.customerId(),
                                goods.customerCode(), goods.customerName(), goods.quantity()))
                        .toList();
        return new RecallResponse(recall.getId(), recall.getNumber(), recall.getStatus(),
                product(product, recall.getProductId()), unit, recall.getDispatchedFrom(), recall.getDispatchedTo(),
                recall.getReason(), recall.getCreatedAt(), recall.getCreatedBy(), recall.getClosedAt(),
                recall.getClosedBy(), recall.getResolution(), recall.getClosingNote(), recall.getVersion(), blocked,
                history != null, sent);
    }

    private WarehouseReference warehouse(UUID organizationId, UUID id) {
        return warehouses.find(organizationId, id)
                .map(found -> new WarehouseReference(id, found.code(), found.name(), found.active()))
                .orElse(new WarehouseReference(id, null, null, false));
    }

    private static ProductReference product(ProductSummary product, UUID id) {
        return product == null ? new ProductReference(id, null, null, false)
                : new ProductReference(id, product.code(), product.name(), product.active());
    }

    private static <T> T inventory(java.util.function.Supplier<T> command) {
        try {
            return command.get();
        } catch (StockCommandRefusedException e) {
            throw new ResponseStatusException(e.reason() == StockCommandRefusedException.Reason.KEY_REUSED
                    ? HttpStatus.CONFLICT : HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
        }
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static String target(Recall recall) {
        return "quality-recall:" + recall.getId();
    }

    private static ResponseStatusException refused(String message) {
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, message);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no such recall.");
    }
}
