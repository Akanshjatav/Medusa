package com.medusa.modules.planning.service;

import com.medusa.contracts.audit.AuditRecorder;
import com.medusa.contracts.organization.OrganizationCalendar;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.inventory.api.AvailableStock;
import com.medusa.modules.inventory.api.ProductLookup;
import com.medusa.modules.inventory.api.ProductSummary;
import com.medusa.modules.inventory.api.ProductUnitSummary;
import com.medusa.modules.inventory.api.StockReservations;
import com.medusa.modules.planning.PlanningModule;
import com.medusa.modules.planning.dto.PageResponse;
import com.medusa.modules.planning.dto.ProductReference;
import com.medusa.modules.planning.dto.ReorderRequest;
import com.medusa.modules.planning.dto.ReorderResponse;
import com.medusa.modules.planning.dto.StockPlanRequest;
import com.medusa.modules.planning.dto.StockPlanResponse;
import com.medusa.modules.planning.dto.Suggestion;
import com.medusa.modules.planning.dto.Suggestions;
import com.medusa.modules.planning.dto.UnitReference;
import com.medusa.modules.planning.dto.WarehouseReference;
import com.medusa.modules.planning.entity.StockPlan;
import com.medusa.modules.planning.repository.StockPlanRepository;
import com.medusa.modules.procurement.api.IncomingStock;
import com.medusa.modules.procurement.api.PurchaseSupply;
import com.medusa.modules.procurement.api.RaisedRequisition;
import com.medusa.modules.procurement.api.RequisitionDraft;
import com.medusa.modules.warehouse.api.WarehouseLookup;
import com.medusa.modules.warehouse.api.WarehouseSummary;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Stock levels to keep, and what to reorder (decision 48). A product is suggested when what is
 * available plus what is on its way is at or below its reorder point; the suggestion fills it up to
 * its maximum. Nothing here changes stock.
 */
@Service
public class PlanningService {

    private static final int CHUNK = 200;

    private final StockPlanRepository plans;
    private final ProductLookup products;
    private final WarehouseLookup warehouses;
    private final StockReservations stock;
    private final PurchaseSupply supply;
    private final OrganizationCalendar calendar;
    private final JdbcClient jdbc;
    private final AuditRecorder audit;
    private final Clock clock;

    PlanningService(StockPlanRepository plans, ProductLookup products, WarehouseLookup warehouses,
            StockReservations stock, PurchaseSupply supply, OrganizationCalendar calendar, JdbcClient jdbc,
            AuditRecorder audit, Clock clock) {
        this.plans = plans;
        this.products = products;
        this.warehouses = warehouses;
        this.stock = stock;
        this.supply = supply;
        this.calendar = calendar;
        this.jdbc = jdbc;
        this.audit = audit;
        this.clock = clock;
    }

    @PreAuthorize("hasAuthority('" + PlanningModule.READ + "')")
    @Transactional(readOnly = true)
    public PageResponse<StockPlanResponse> list(AuthenticatedUser caller, int page, int size, UUID warehouseId,
            UUID productId) {
        UUID organizationId = caller.organizationId();
        Page<StockPlan> found = plans.search(organizationId, warehouseId, productId,
                PageRequest.of(page, size, Sort.by("warehouseId", "productId")));
        Map<UUID, ProductSummary> known = products(organizationId, found.map(StockPlan::getProductId).toList());
        Map<UUID, WarehouseReference> places = new HashMap<>();
        return PageResponse.from(found, plan -> response(plan, known.get(plan.getProductId()),
                places.computeIfAbsent(plan.getWarehouseId(), id -> warehouse(organizationId, id))));
    }

    @PreAuthorize("hasAuthority('" + PlanningModule.READ + "')")
    @Transactional(readOnly = true)
    public StockPlanResponse get(AuthenticatedUser caller, UUID warehouseId, UUID productId) {
        UUID organizationId = caller.organizationId();
        StockPlan plan = plans.findByOrganizationIdAndWarehouseIdAndProductId(organizationId, warehouseId, productId)
                .orElseThrow(() -> notFound("There is no stock plan for this product in this warehouse."));
        return response(plan, products.find(organizationId, productId).orElse(null),
                warehouse(organizationId, warehouseId));
    }

    /** Creates or replaces the plan of a product in a warehouse. */
    @PreAuthorize("hasAuthority('" + PlanningModule.MANAGE + "')")
    @Transactional
    public StockPlanResponse set(AuthenticatedUser caller, UUID warehouseId, UUID productId, StockPlanRequest request) {
        UUID organizationId = caller.organizationId();
        WarehouseSummary place = warehouses.find(organizationId, warehouseId)
                .orElseThrow(() -> notFound("There is no such warehouse."));
        ProductSummary product = products.find(organizationId, productId)
                .orElseThrow(() -> notFound("There is no such product."));
        if (request.minimum().compareTo(request.reorderPoint()) > 0) {
            throw refused("The minimum must not be above the reorder point.");
        }
        if (request.reorderPoint().compareTo(request.maximum()) >= 0) {
            throw refused("The maximum must be above the reorder point.");
        }
        int decimals = product.unit(product.baseUnitId()).map(ProductUnitSummary::decimalPlaces).orElse(4);
        for (BigDecimal level : List.of(request.minimum(), request.reorderPoint(), request.maximum())) {
            if (level.stripTrailingZeros().scale() > decimals) {
                throw refused("A quantity of " + product.code() + " may have at most " + decimals + " decimals.");
            }
        }
        StockPlan plan = plans.findByOrganizationIdAndWarehouseIdAndProductId(organizationId, warehouseId, productId)
                .orElseGet(() -> new StockPlan(organizationId, warehouseId, productId));
        plan.change(request.minimum(), request.reorderPoint(), request.maximum(), request.leadTimeDays(), caller.id(),
                clock.instant().truncatedTo(ChronoUnit.MICROS));
        plan = plans.saveAndFlush(plan);
        audit.record(caller, "planning.plan.changed", "planning-plan:" + warehouseId + ":" + productId,
                product.code() + " in " + place.code());
        return response(plan, product, warehouse(organizationId, warehouseId));
    }

    @PreAuthorize("hasAuthority('" + PlanningModule.MANAGE + "')")
    @Transactional
    public void delete(AuthenticatedUser caller, UUID warehouseId, UUID productId) {
        StockPlan plan = plans.findByOrganizationIdAndWarehouseIdAndProductId(caller.organizationId(), warehouseId,
                productId).orElseThrow(() -> notFound("There is no stock plan for this product in this warehouse."));
        plans.delete(plan);
        audit.record(caller, "planning.plan.deleted", "planning-plan:" + warehouseId + ":" + productId, null);
    }

    /** What to reorder for the warehouse now: products short first, then by code. */
    @PreAuthorize("hasAuthority('" + PlanningModule.READ + "')")
    @Transactional(readOnly = true)
    public Suggestions suggestions(AuthenticatedUser caller, UUID warehouseId) {
        UUID organizationId = caller.organizationId();
        WarehouseReference place = warehouses.find(organizationId, warehouseId)
                .map(found -> new WarehouseReference(warehouseId, found.code(), found.name(), found.active()))
                .orElseThrow(() -> notFound("There is no such warehouse."));
        List<StockPlan> its = plans.findByOrganizationIdAndWarehouseId(organizationId, warehouseId);
        LocalDate today = calendar.today(organizationId);
        return new Suggestions(place, today, its.size(), suggest(caller, warehouseId, its, today));
    }

    /**
     * Makes one draft requisition of the warehouse's suggestions, or of those named. The requisition
     * counts as requested at once, so asking again suggests nothing more; two requests at once for one
     * warehouse wait for each other.
     */
    @PreAuthorize("hasAuthority('" + PlanningModule.MANAGE + "')")
    @Transactional
    public ReorderResponse reorder(AuthenticatedUser caller, ReorderRequest request) {
        UUID organizationId = caller.organizationId();
        UUID warehouseId = request.warehouseId();
        if (warehouses.find(organizationId, warehouseId).isEmpty()) {
            throw notFound("There is no such warehouse.");
        }
        jdbc.sql("select pg_advisory_xact_lock(hashtextextended(:key, 0))")
                .param("key", "planning.reorder:" + organizationId + ":" + warehouseId)
                .query(Object.class).list();
        Set<UUID> wanted = request.productIds() == null ? Set.of() : new HashSet<>(request.productIds());
        List<StockPlan> its = plans.findByOrganizationIdAndWarehouseId(organizationId, warehouseId).stream()
                .filter(plan -> wanted.isEmpty() || wanted.contains(plan.getProductId()))
                .toList();
        LocalDate today = calendar.today(organizationId);
        List<Suggestion> lines = suggest(caller, warehouseId, its, today);
        if (lines.isEmpty()) {
            throw refused("Nothing needs reordering: what is available and on its way covers every reorder point.");
        }
        String note = request.note() == null || request.note().isBlank() ? "Made from reorder suggestions"
                : request.note().strip();
        RaisedRequisition made = supply.raise(caller, new RequisitionDraft(warehouseId,
                lines.stream().map(Suggestion::neededBy).min(Comparator.naturalOrder()).orElse(today), note,
                lines.stream().map(line -> new RequisitionDraft.Line(line.product().id(), line.unit().id(),
                        line.quantity(), "Projected " + plain(line.projected()) + ", reorder point "
                                + plain(line.reorderPoint()) + ", maximum " + plain(line.maximum())))
                        .toList()));
        audit.record(caller, "planning.reorder.requested", "procurement-requisition:" + made.id(),
                made.number() + ": " + lines.size() + (lines.size() == 1 ? " product" : " products"));
        return new ReorderResponse(made.id(), made.number(), lines);
    }

    private List<Suggestion> suggest(AuthenticatedUser caller, UUID warehouseId, List<StockPlan> its,
            LocalDate today) {
        UUID organizationId = caller.organizationId();
        List<UUID> ids = its.stream().map(StockPlan::getProductId).toList();
        Map<UUID, ProductSummary> known = products(organizationId, ids);
        Map<UUID, AvailableStock> available = new HashMap<>();
        Map<UUID, IncomingStock> incoming = new HashMap<>();
        for (int from = 0; from < ids.size(); from += CHUNK) {
            List<UUID> part = ids.subList(from, Math.min(ids.size(), from + CHUNK));
            stock.availability(caller, warehouseId, part).forEach(found -> available.put(found.productId(), found));
            supply.incoming(organizationId, warehouseId, part).forEach(found -> incoming.put(found.productId(), found));
        }
        List<Suggestion> result = new ArrayList<>();
        for (StockPlan plan : its) {
            ProductSummary product = known.get(plan.getProductId());
            if (product == null || !product.active()) {
                continue;
            }
            BigDecimal free = available.containsKey(product.id()) ? available.get(product.id()).available()
                    : BigDecimal.ZERO;
            IncomingStock coming = incoming.get(product.id());
            BigDecimal onOrder = coming == null ? BigDecimal.ZERO : coming.onOrder();
            BigDecimal requested = coming == null ? BigDecimal.ZERO : coming.requested();
            BigDecimal projected = free.add(onOrder).add(requested);
            if (projected.compareTo(plan.getReorderPoint()) > 0) {
                continue;
            }
            ProductUnitSummary base = product.unit(product.baseUnitId()).orElseThrow();
            BigDecimal quantity = plan.getMaximum().subtract(projected).setScale(base.decimalPlaces(), RoundingMode.CEILING);
            if (quantity.signum() <= 0) {
                continue;
            }
            result.add(new Suggestion(new ProductReference(product.id(), product.code(), product.name(), true),
                    new UnitReference(base.unitId(), base.code(), base.name()), plan.getMinimum(),
                    plan.getReorderPoint(), plan.getMaximum(), free, onOrder, requested, projected,
                    free.compareTo(plan.getMinimum()) < 0, quantity, today.plusDays(plan.getLeadTimeDays())));
        }
        result.sort(Comparator.comparing((Suggestion suggestion) -> !suggestion.belowMinimum())
                .thenComparing(suggestion -> suggestion.product().code()));
        return result;
    }

    private Map<UUID, ProductSummary> products(UUID organizationId, List<UUID> ids) {
        Map<UUID, ProductSummary> known = new HashMap<>();
        List<UUID> distinct = ids.stream().distinct().toList();
        for (int from = 0; from < distinct.size(); from += CHUNK) {
            products.findAll(organizationId, distinct.subList(from, Math.min(distinct.size(), from + CHUNK)))
                    .forEach(product -> known.put(product.id(), product));
        }
        return known;
    }

    private static StockPlanResponse response(StockPlan plan, ProductSummary product, WarehouseReference warehouse) {
        ProductReference reference = product == null ? new ProductReference(plan.getProductId(), null, null, false)
                : new ProductReference(product.id(), product.code(), product.name(), product.active());
        UnitReference unit = product == null ? null : product.unit(product.baseUnitId())
                .map(base -> new UnitReference(base.unitId(), base.code(), base.name())).orElse(null);
        return new StockPlanResponse(warehouse, reference, unit, plan.getMinimum(), plan.getReorderPoint(),
                plan.getMaximum(), plan.getLeadTimeDays(), plan.getUpdatedAt(), plan.getUpdatedBy(),
                plan.getVersion() == null ? 0 : plan.getVersion());
    }

    private WarehouseReference warehouse(UUID organizationId, UUID id) {
        return warehouses.find(organizationId, id)
                .map(found -> new WarehouseReference(id, found.code(), found.name(), found.active()))
                .orElse(new WarehouseReference(id, null, null, false));
    }

    private static String plain(BigDecimal quantity) {
        return quantity.stripTrailingZeros().toPlainString();
    }

    private static ResponseStatusException refused(String message) {
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, message);
    }

    private static ResponseStatusException notFound(String message) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, message);
    }
}
