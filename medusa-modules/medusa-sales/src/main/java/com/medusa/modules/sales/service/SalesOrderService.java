package com.medusa.modules.sales.service;

import static com.medusa.modules.sales.service.SalesReferences.conflict;
import static com.medusa.modules.sales.service.SalesReferences.refused;

import com.medusa.contracts.audit.AuditRecorder;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.inventory.api.ProductSummary;
import com.medusa.modules.inventory.api.ReservationLine;
import com.medusa.modules.inventory.api.ReservedStock;
import com.medusa.modules.inventory.api.StockCommandRefusedException;
import com.medusa.modules.inventory.api.StockReservationRequest;
import com.medusa.modules.inventory.api.StockReservations;
import com.medusa.modules.sales.SalesModule;
import com.medusa.modules.sales.domain.DispatchStatus;
import com.medusa.modules.sales.domain.SalesOrderStatus;
import com.medusa.modules.sales.dto.DispatchSummary;
import com.medusa.modules.sales.entity.Dispatch;
import com.medusa.modules.sales.dto.ReturnSummary;
import com.medusa.modules.sales.repository.CustomerReturnRepository;
import com.medusa.modules.sales.repository.DispatchRepository;
import com.medusa.modules.sales.dto.AddressView;
import com.medusa.modules.sales.dto.CustomerReference;
import com.medusa.modules.sales.dto.PageResponse;
import com.medusa.modules.sales.dto.SalesOrderLineRequest;
import com.medusa.modules.sales.dto.SalesOrderLineResponse;
import com.medusa.modules.sales.dto.SalesOrderListItem;
import com.medusa.modules.sales.dto.SalesOrderRequest;
import com.medusa.modules.sales.dto.SalesOrderResponse;
import com.medusa.modules.sales.dto.StockAvailability;
import com.medusa.modules.sales.entity.Customer;
import com.medusa.modules.sales.entity.CustomerAddress;
import com.medusa.modules.sales.entity.DeliveryAddress;
import com.medusa.modules.sales.entity.SalesOrder;
import com.medusa.modules.sales.entity.SalesOrderLine;
import com.medusa.modules.sales.repository.CustomerRepository;
import com.medusa.modules.sales.repository.SalesNumberSequences;
import com.medusa.modules.sales.repository.SalesOrderLineRepository;
import com.medusa.modules.sales.repository.SalesOrderRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Sales orders: draft, confirmed (stock reserved), and cancelled (stock given back). Dispatching
 * is Step 4. Every change locks the order; reservations are made through Inventory's published
 * API in the same transaction, so an order and its reservations always change together (decision 40).
 */
@Service
public class SalesOrderService {

    static final String NUMBER_KIND = "SO";

    static final Set<SalesOrderStatus> RESERVING =
            EnumSet.of(SalesOrderStatus.CONFIRMED, SalesOrderStatus.PARTLY_DISPATCHED);
    private static final Set<SalesOrderStatus> CANCELLABLE =
            EnumSet.of(SalesOrderStatus.DRAFT, SalesOrderStatus.CONFIRMED);

    private final SalesOrderRepository orders;
    private final SalesOrderLineRepository lines;
    private final CustomerRepository customers;
    private final SalesNumberSequences numbers;
    private final SalesReferences references;
    private final StockReservations stock;
    private final DispatchRepository dispatches;
    private final CustomerReturnRepository returns;
    private final AuditRecorder audit;
    private final Clock clock;

    SalesOrderService(SalesOrderRepository orders, SalesOrderLineRepository lines, CustomerRepository customers,
            SalesNumberSequences numbers, SalesReferences references, StockReservations stock,
            DispatchRepository dispatches, CustomerReturnRepository returns, AuditRecorder audit, Clock clock) {
        this.dispatches = dispatches;
        this.returns = returns;
        this.orders = orders;
        this.lines = lines;
        this.customers = customers;
        this.numbers = numbers;
        this.references = references;
        this.stock = stock;
        this.audit = audit;
        this.clock = clock;
    }

    /** Searches the number and the customer's reference. Each filter is left out when null. */
    @PreAuthorize("hasAuthority('" + SalesModule.ORDER_READ + "')")
    @Transactional(readOnly = true)
    public PageResponse<SalesOrderListItem> list(AuthenticatedUser caller, int page, int size, String search,
            SalesOrderStatus status, UUID customerId, UUID warehouseId, Sort sort) {
        UUID organizationId = caller.organizationId();
        Page<SalesOrder> found = orders.search(organizationId, status, customerId, warehouseId,
                Texts.containing(search), PageRequest.of(page, size, sort));
        Map<UUID, CustomerReference> known = customerReferences(organizationId,
                found.stream().map(SalesOrder::getCustomerId).toList());
        return PageResponse.from(found, order -> {
            List<SalesOrderLine> current = lines.findBySalesOrderIdOrderByLineNumber(order.getId());
            return new SalesOrderListItem(order.getId(), order.getNumber(), order.getStatus(),
                    known.get(order.getCustomerId()), references.warehouse(organizationId, order.getWarehouseId()),
                    order.getRequestedOn(), order.getCustomerReference(), current.size(),
                    fullyReserved(order, current), order.getCreatedAt());
        });
    }

    /** An order of another organization gives the same answer as one that does not exist. */
    @PreAuthorize("hasAuthority('" + SalesModule.ORDER_READ + "')")
    @Transactional(readOnly = true)
    public SalesOrderResponse get(AuthenticatedUser caller, UUID id) {
        return response(caller, orders.findByIdAndOrganizationId(id, caller.organizationId())
                .orElseThrow(SalesOrderService::notFound));
    }

    /** On hand, reserved and available stock of the products in the warehouse. */
    @PreAuthorize("hasAuthority('" + SalesModule.ORDER_READ + "')")
    @Transactional(readOnly = true)
    public List<StockAvailability> availability(AuthenticatedUser caller, UUID warehouseId,
            Collection<UUID> productIds) {
        Map<UUID, ProductSummary> known = references.products(caller.organizationId(), productIds);
        return stock.availability(caller, warehouseId, known.keySet()).stream()
                .map(found -> new StockAvailability(found.productId(),
                        SalesReferences.baseUnit(known, found.productId()), found.onHand(), found.reserved(),
                        found.available()))
                .toList();
    }

    @PreAuthorize("hasAuthority('" + SalesModule.ORDER_MANAGE + "')")
    @Transactional
    public SalesOrderResponse create(AuthenticatedUser caller, SalesOrderRequest request) {
        SalesOrder order = new SalesOrder(caller.organizationId(),
                numbers.next(caller.organizationId(), NUMBER_KIND), caller.id());
        order = fill(caller, order, request);
        audit.record(caller, "sales.order.created", target(order), order.getNumber());
        return response(caller, order);
    }

    /** Only a draft can be changed. */
    @PreAuthorize("hasAuthority('" + SalesModule.ORDER_MANAGE + "')")
    @Transactional
    public SalesOrderResponse update(AuthenticatedUser caller, UUID id, SalesOrderRequest request) {
        SalesOrder order = lock(caller, id);
        requireStatus(order, EnumSet.of(SalesOrderStatus.DRAFT), "Only a draft order can be changed.");
        order = fill(caller, order, request);
        audit.record(caller, "sales.order.updated", target(order), order.getNumber());
        return response(caller, order);
    }

    /**
     * Reserves the stock of every line. When a line is short the order is refused, unless
     * {@code partial}: then what is available is reserved and the rest can be reserved later.
     */
    @PreAuthorize("hasAuthority('" + SalesModule.ORDER_MANAGE + "')")
    @Transactional
    public SalesOrderResponse confirm(AuthenticatedUser caller, UUID id, boolean partial) {
        UUID organizationId = caller.organizationId();
        SalesOrder order = lock(caller, id);
        requireStatus(order, EnumSet.of(SalesOrderStatus.DRAFT), "Only a draft order can be confirmed.");
        Customer customer = requireActiveCustomer(organizationId, order.getCustomerId());
        if (order.getAddress() == null) {
            DeliveryAddress address = customer.defaultAddress().map(DeliveryAddress::of).orElseThrow(
                    () -> refused("Add a delivery address to customer " + customer.getCode() + " first."));
            order.describe(order.getCustomerId(), order.getWarehouseId(), order.getRequestedOn(),
                    order.getCustomerReference(), order.getNote(), address);
        }
        references.requireActiveWarehouse(organizationId, order.getWarehouseId());
        List<SalesOrderLine> current = lines.findBySalesOrderIdOrderByLineNumber(order.getId());
        references.requireUsableLines(organizationId, current.stream()
                .map(line -> new SalesReferences.Line(line.getProductId(), line.getUnitId(), line.getQuantity())).toList());
        Map<String, ReservedStock> reserved = reserve(caller, order, partial, current.stream()
                .map(line -> new ReservationLine(line.holder(), line.getProductId(), line.getUnitId(),
                        line.getQuantity()))
                .toList());
        for (SalesOrderLine line : current) {
            ReservedStock result = reserved.get(line.holder());
            line.reserved(result.requested(), result.reserved());
        }
        lines.saveAllAndFlush(current);
        order.confirm(caller.id(), clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS));
        order = orders.saveAndFlush(order);
        audit.record(caller, "sales.order.confirmed", target(order), order.getNumber()
                + (fullyReserved(order, current) ? "" : ", partly reserved"));
        return response(caller, order);
    }

    /**
     * Tries again to reserve what a confirmed order is still short of, such as after a goods
     * receipt. Reserves what is available; nothing is refused for being short.
     */
    @PreAuthorize("hasAuthority('" + SalesModule.ORDER_MANAGE + "')")
    @Transactional
    public SalesOrderResponse reserveShortfall(AuthenticatedUser caller, UUID id) {
        SalesOrder order = lock(caller, id);
        requireStatus(order, RESERVING, "Only a confirmed order can reserve stock.");
        List<SalesOrderLine> current = lines.findBySalesOrderIdOrderByLineNumber(order.getId());
        List<SalesOrderLine> shortLines = current.stream().filter(line -> line.shortfall().signum() > 0).toList();
        if (shortLines.isEmpty()) {
            return response(caller, order);
        }
        references.requireActiveWarehouse(caller.organizationId(), order.getWarehouseId());
        Map<UUID, ProductSummary> known = references.products(caller.organizationId(),
                shortLines.stream().map(SalesOrderLine::getProductId).toList());
        List<ReservationLine> wanted = new ArrayList<>();
        for (SalesOrderLine line : shortLines) {
            ProductSummary product = known.get(line.getProductId());
            if (product == null) {
                throw refused("Line " + line.getLineNumber() + ": the product no longer exists.");
            }
            wanted.add(new ReservationLine(line.holder(), line.getProductId(), product.baseUnitId(), line.open()));
        }
        Map<String, ReservedStock> reserved = reserve(caller, order, true, wanted);
        BigDecimal added = BigDecimal.ZERO;
        for (SalesOrderLine line : shortLines) {
            BigDecimal now = reserved.get(line.holder()).reserved();
            added = added.add(now.subtract(line.getReserved()));
            line.reserved(line.getBaseQuantity(), now);
        }
        lines.saveAllAndFlush(shortLines);
        order = orders.saveAndFlush(touch(order));
        audit.record(caller, "sales.order.reserved", target(order), order.getNumber() + ", "
                + added.stripTrailingZeros().toPlainString() + " more reserved");
        return response(caller, order);
    }

    /** Gives every reservation back. Not once goods were dispatched. */
    @PreAuthorize("hasAuthority('" + SalesModule.ORDER_MANAGE + "')")
    @Transactional
    public SalesOrderResponse cancel(AuthenticatedUser caller, UUID id) {
        SalesOrder order = lock(caller, id);
        requireStatus(order, CANCELLABLE, "This order can no longer be cancelled.");
        List<SalesOrderLine> current = lines.findBySalesOrderIdOrderByLineNumber(order.getId());
        if (current.stream().anyMatch(line -> line.getDispatched().signum() > 0)) {
            throw conflict("Goods were dispatched for " + order.getNumber() + "; close it instead.");
        }
        if (order.getStatus() == SalesOrderStatus.CONFIRMED) {
            stock.release(caller, current.stream().map(SalesOrderLine::holder).toList());
            current.forEach(SalesOrderLine::released);
            lines.saveAllAndFlush(current);
        }
        order.cancel(caller.id(), now());
        dropDraftDispatches(order);
        order = orders.saveAndFlush(order);
        audit.record(caller, "sales.order.cancelled", target(order), order.getNumber());
        return response(caller, order);
    }

    /**
     * Nothing more will be dispatched: what is still reserved is given back and draft dispatches are
     * cancelled. Only for an order with goods dispatched; one without is cancelled instead.
     */
    @PreAuthorize("hasAuthority('" + SalesModule.ORDER_MANAGE + "')")
    @Transactional
    public SalesOrderResponse close(AuthenticatedUser caller, UUID id) {
        SalesOrder order = lock(caller, id);
        requireStatus(order, EnumSet.of(SalesOrderStatus.PARTLY_DISPATCHED, SalesOrderStatus.DISPATCHED),
                "Only an order with goods dispatched can be closed; cancel it instead.");
        List<SalesOrderLine> current = lines.findBySalesOrderIdOrderByLineNumber(order.getId());
        stock.release(caller, current.stream().map(SalesOrderLine::holder).toList());
        current.forEach(SalesOrderLine::released);
        lines.saveAllAndFlush(current);
        order.close(caller.id(), now());
        dropDraftDispatches(order);
        order = orders.saveAndFlush(order);
        audit.record(caller, "sales.order.closed", target(order), order.getNumber());
        return response(caller, order);
    }

    private void dropDraftDispatches(SalesOrder order) {
        List<Dispatch> drafts = dispatches.findBySalesOrderIdAndStatusOrderByNumber(order.getId(),
                DispatchStatus.DRAFT);
        drafts.forEach(draft -> draft.cancel(now()));
        dispatches.saveAllAndFlush(drafts);
    }

    private java.time.Instant now() {
        return clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }

    private Map<String, ReservedStock> reserve(AuthenticatedUser caller, SalesOrder order, boolean partial,
            List<ReservationLine> wanted) {
        try {
            return stock.reserve(caller, new StockReservationRequest(order.getWarehouseId(), partial, wanted))
                    .stream().collect(Collectors.toMap(ReservedStock::holder, Function.identity()));
        } catch (StockCommandRefusedException e) {
            throw new ResponseStatusException(e.reason() == StockCommandRefusedException.Reason.NOT_ENOUGH_STOCK
                    ? HttpStatus.CONFLICT : HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
        }
    }

    private SalesOrder fill(AuthenticatedUser caller, SalesOrder order, SalesOrderRequest request) {
        UUID organizationId = caller.organizationId();
        Customer customer = requireActiveCustomer(organizationId, request.customerId());
        DeliveryAddress address;
        if (request.deliveryAddressId() != null) {
            CustomerAddress chosen = customer.address(request.deliveryAddressId()).orElseThrow(
                    () -> refused("Customer " + customer.getCode() + " has no such delivery address."));
            address = DeliveryAddress.of(chosen);
        } else {
            address = customer.defaultAddress().map(DeliveryAddress::of).orElse(null);
        }
        references.requireActiveWarehouse(organizationId, request.warehouseId());
        references.requireUsableLines(organizationId, request.lines().stream()
                .map(line -> new SalesReferences.Line(line.productId(), line.unitId(), line.quantity())).toList());
        order.describe(customer.getId(), request.warehouseId(), request.requestedOn(),
                Texts.optional(request.customerReference()), Texts.optional(request.note()), address);
        order = orders.saveAndFlush(touch(order));
        lines.deleteBySalesOrderId(order.getId());
        List<SalesOrderLine> replaced = new ArrayList<>();
        int number = 1;
        for (SalesOrderLineRequest line : request.lines()) {
            replaced.add(new SalesOrderLine(organizationId, order.getId(), number++, line.productId(), line.unitId(),
                    line.quantity(), Texts.optional(line.note())));
        }
        lines.saveAllAndFlush(replaced);
        return order;
    }

    /** Line changes alone do not change the order row; this makes its change time move. */
    private SalesOrder touch(SalesOrder order) {
        order.touch(now());
        return order;
    }

    private Customer requireActiveCustomer(UUID organizationId, UUID customerId) {
        Customer customer = customers.findByIdAndOrganizationId(customerId, organizationId)
                .orElseThrow(() -> refused("The customer does not exist."));
        if (!customer.isActive()) {
            throw refused("Customer " + customer.getCode() + " is inactive.");
        }
        return customer;
    }

    private SalesOrder lock(AuthenticatedUser caller, UUID id) {
        return orders.lockByIdAndOrganizationId(id, caller.organizationId()).orElseThrow(SalesOrderService::notFound);
    }

    private static void requireStatus(SalesOrder order, Set<SalesOrderStatus> allowed, String message) {
        if (!allowed.contains(order.getStatus())) {
            throw conflict(message + " " + order.getNumber() + " is " + describe(order.getStatus()) + ".");
        }
    }

    static String describe(Enum<?> status) {
        return status.name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    private static boolean fullyReserved(SalesOrder order, List<SalesOrderLine> current) {
        return RESERVING.contains(order.getStatus())
                && current.stream().allMatch(line -> line.shortfall().signum() == 0);
    }

    Map<UUID, CustomerReference> customerReferences(UUID organizationId, Collection<UUID> ids) {
        return ids.stream().distinct()
                .map(id -> customers.findByIdAndOrganizationId(id, organizationId).orElse(null))
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toMap(Customer::getId, SalesOrderService::reference));
    }

    static CustomerReference reference(Customer customer) {
        return new CustomerReference(customer.getId(), customer.getCode(), customer.getName(), customer.isActive());
    }

    /** Without a permission check, for callers that made their own. */
    SalesOrderResponse response(AuthenticatedUser caller, SalesOrder order) {
        UUID organizationId = caller.organizationId();
        List<SalesOrderLine> current = lines.findBySalesOrderIdOrderByLineNumber(order.getId());
        Map<UUID, ProductSummary> known = references.products(organizationId,
                current.stream().map(SalesOrderLine::getProductId).toList());
        List<SalesOrderLineResponse> described = current.stream().map(line -> new SalesOrderLineResponse(
                line.getLineNumber(), SalesReferences.product(known, line.getProductId()),
                SalesReferences.unit(known, line.getProductId(), line.getUnitId()), line.getQuantity(),
                SalesReferences.baseUnit(known, line.getProductId()), line.getBaseQuantity(), line.getReserved(),
                line.getDispatched(), line.getReturned(),
                // Only an order that still holds stock can be short; a closed one will get no more.
                RESERVING.contains(order.getStatus()) ? line.shortfall() : java.math.BigDecimal.ZERO,
                line.getNote())).toList();
        CustomerReference customer = customers.findByIdAndOrganizationId(order.getCustomerId(), organizationId)
                .map(SalesOrderService::reference)
                .orElse(new CustomerReference(order.getCustomerId(), null, null, false));
        return new SalesOrderResponse(order.getId(), order.getNumber(), order.getStatus(), customer,
                references.warehouse(organizationId, order.getWarehouseId()), order.getRequestedOn(),
                order.getCustomerReference(), order.getNote(), AddressView.of(order.getAddress()),
                fullyReserved(order, current), described, order.getCreatedAt(), order.getUpdatedAt(),
                order.getCreatedBy(), order.getConfirmedAt(), order.getConfirmedBy(), order.getCancelledAt(),
                order.getCancelledBy(), order.getClosedAt(), order.getClosedBy(),
                dispatches.findBySalesOrderIdOrderByNumber(order.getId()).stream()
                        .map(found -> new DispatchSummary(found.getId(), found.getNumber(), found.getStatus(),
                                found.getPostingDate()))
                        .toList(),
                returns.findBySalesOrderIdOrderByNumber(order.getId()).stream()
                        .map(found -> new ReturnSummary(found.getId(), found.getNumber(), found.getStatus(),
                                found.getPostingDate()))
                        .toList());
    }

    static String target(SalesOrder order) {
        return "sales-order:" + order.getId();
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no such sales order.");
    }
}
