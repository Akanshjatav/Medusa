package com.medusa.modules.sales.service;

import static com.medusa.modules.sales.service.SalesReferences.conflict;
import static com.medusa.modules.sales.service.SalesReferences.refused;

import com.medusa.contracts.audit.AuditRecorder;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.inventory.api.IssuedStock;
import com.medusa.modules.inventory.api.ProductSummary;
import com.medusa.modules.inventory.api.ReservedIssueLine;
import com.medusa.modules.inventory.api.StockCommandRefusedException;
import com.medusa.modules.inventory.api.StockIssue;
import com.medusa.modules.inventory.api.StockReservations;
import com.medusa.modules.sales.SalesModule;
import com.medusa.modules.sales.domain.DispatchStatus;
import com.medusa.modules.sales.domain.SalesOrderStatus;
import com.medusa.modules.sales.dto.AddressView;
import com.medusa.modules.sales.dto.CustomerReference;
import com.medusa.modules.sales.dto.DispatchLineRequest;
import com.medusa.modules.sales.dto.DispatchLineResponse;
import com.medusa.modules.sales.dto.DispatchListItem;
import com.medusa.modules.sales.dto.DispatchRequest;
import com.medusa.modules.sales.dto.DispatchResponse;
import com.medusa.modules.sales.dto.PageResponse;
import com.medusa.modules.sales.dto.SalesOrderSummary;
import com.medusa.modules.sales.entity.Dispatch;
import com.medusa.modules.sales.entity.DispatchLine;
import com.medusa.modules.sales.entity.SalesOrder;
import com.medusa.modules.sales.entity.SalesOrderLine;
import com.medusa.modules.sales.repository.DispatchLineRepository;
import com.medusa.modules.sales.repository.DispatchRepository;
import com.medusa.modules.sales.repository.SalesNumberSequences;
import com.medusa.modules.sales.repository.SalesOrderLineRepository;
import com.medusa.modules.sales.repository.SalesOrderRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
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
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Dispatches of confirmed sales orders (decision 41). A draft changes nothing. Posting issues the
 * reserved stock through {@link StockReservations} in this service's transaction, adds the
 * quantities to the order lines and moves the order on, all or nothing. A dispatch is posted at
 * most once: the dispatch and its order are locked while posting, and Inventory keeps the
 * dispatch's key, so a repeated or simultaneous post gives the same single stock document.
 */
@Service
public class DispatchService {

    static final String NUMBER_KIND = "DN";

    private final DispatchRepository dispatches;
    private final DispatchLineRepository lines;
    private final SalesOrderRepository orders;
    private final SalesOrderLineRepository orderLines;
    private final SalesOrderService orderService;
    private final SalesNumberSequences numbers;
    private final SalesReferences references;
    private final StockReservations stock;
    private final AuditRecorder audit;
    private final Clock clock;

    DispatchService(DispatchRepository dispatches, DispatchLineRepository lines, SalesOrderRepository orders,
            SalesOrderLineRepository orderLines, SalesOrderService orderService, SalesNumberSequences numbers,
            SalesReferences references, StockReservations stock, AuditRecorder audit, Clock clock) {
        this.dispatches = dispatches;
        this.lines = lines;
        this.orders = orders;
        this.orderLines = orderLines;
        this.orderService = orderService;
        this.numbers = numbers;
        this.references = references;
        this.stock = stock;
        this.audit = audit;
        this.clock = clock;
    }

    /** Searches the number and the carrier's reference. Each filter is left out when null. */
    @PreAuthorize("hasAuthority('" + SalesModule.ORDER_READ + "')")
    @Transactional(readOnly = true)
    public PageResponse<DispatchListItem> list(AuthenticatedUser caller, int page, int size, String search,
            DispatchStatus status, UUID salesOrderId, Sort sort) {
        UUID organizationId = caller.organizationId();
        Page<Dispatch> found = dispatches.search(organizationId, status, salesOrderId, Texts.containing(search),
                PageRequest.of(page, size, sort));
        Map<UUID, SalesOrder> owners = new HashMap<>();
        for (Dispatch dispatch : found) {
            owners.computeIfAbsent(dispatch.getSalesOrderId(),
                    id -> orders.findByIdAndOrganizationId(id, organizationId).orElseThrow());
        }
        Map<UUID, CustomerReference> customers = orderService.customerReferences(organizationId,
                owners.values().stream().map(SalesOrder::getCustomerId).toList());
        return PageResponse.from(found, dispatch -> {
            SalesOrder order = owners.get(dispatch.getSalesOrderId());
            return new DispatchListItem(dispatch.getId(), dispatch.getNumber(), dispatch.getStatus(), summary(order),
                    customers.get(order.getCustomerId()),
                    references.warehouse(organizationId, dispatch.getWarehouseId()), dispatch.getCarrierReference(),
                    lines.findByDispatchIdOrderByLineNumber(dispatch.getId()).size(), dispatch.getCreatedAt(),
                    dispatch.getPostingDate());
        });
    }

    /** A dispatch of another organization gives the same answer as one that does not exist. */
    @PreAuthorize("hasAuthority('" + SalesModule.ORDER_READ + "')")
    @Transactional(readOnly = true)
    public DispatchResponse get(AuthenticatedUser caller, UUID id) {
        return response(caller, dispatches.findByIdAndOrganizationId(id, caller.organizationId())
                .orElseThrow(DispatchService::notFound));
    }

    /** A draft dispatch of reserved stock. Issues nothing yet. */
    @PreAuthorize("hasAuthority('" + SalesModule.DISPATCH + "')")
    @Transactional
    public DispatchResponse create(AuthenticatedUser caller, UUID salesOrderId, DispatchRequest request) {
        SalesOrder order = orders.findByIdAndOrganizationId(salesOrderId, caller.organizationId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no such sales order."));
        requireDispatchable(order);
        Dispatch dispatch = new Dispatch(caller.organizationId(), numbers.next(caller.organizationId(), NUMBER_KIND),
                order.getId(), order.getWarehouseId(), caller.id());
        dispatch = fill(caller, dispatch, order, request);
        audit.record(caller, "sales.dispatch.created", target(dispatch),
                dispatch.getNumber() + " for " + order.getNumber());
        return response(caller, dispatch);
    }

    /** Only a draft can be changed. */
    @PreAuthorize("hasAuthority('" + SalesModule.DISPATCH + "')")
    @Transactional
    public DispatchResponse update(AuthenticatedUser caller, UUID id, DispatchRequest request) {
        Dispatch dispatch = lock(caller, id);
        requireDraft(dispatch, "Only a draft dispatch can be changed.");
        SalesOrder order = orders.findByIdAndOrganizationId(dispatch.getSalesOrderId(), caller.organizationId())
                .orElseThrow();
        requireDispatchable(order);
        dispatch = fill(caller, dispatch, order, request);
        audit.record(caller, "sales.dispatch.updated", target(dispatch), dispatch.getNumber());
        return response(caller, dispatch);
    }

    @PreAuthorize("hasAuthority('" + SalesModule.DISPATCH + "')")
    @Transactional
    public DispatchResponse cancel(AuthenticatedUser caller, UUID id) {
        Dispatch dispatch = lock(caller, id);
        requireDraft(dispatch, "Only a draft dispatch can be cancelled.");
        dispatch.cancel(now());
        audit.record(caller, "sales.dispatch.cancelled", target(dispatch), dispatch.getNumber());
        return response(caller, dispatches.saveAndFlush(dispatch));
    }

    /**
     * Issues the stock and adds the quantities to the order, in one transaction. Posting a dispatch
     * that is already posted changes nothing and returns it, so a retry is always safe.
     */
    @PreAuthorize("hasAuthority('" + SalesModule.DISPATCH + "')")
    @Transactional
    public DispatchResponse post(AuthenticatedUser caller, UUID id) {
        Dispatch dispatch = lock(caller, id);
        if (dispatch.getStatus() == DispatchStatus.POSTED) {
            return response(caller, dispatch);
        }
        requireDraft(dispatch, "Only a draft dispatch can be posted.");
        SalesOrder order = orders.lockByIdAndOrganizationId(dispatch.getSalesOrderId(), caller.organizationId())
                .orElseThrow();
        requireDispatchable(order);
        List<DispatchLine> sent = lines.findByDispatchIdOrderByLineNumber(dispatch.getId());
        List<SalesOrderLine> ordered = orderLines.findBySalesOrderIdOrderByLineNumber(order.getId());
        Map<UUID, SalesOrderLine> byId = ordered.stream()
                .collect(Collectors.toMap(SalesOrderLine::getId, Function.identity()));
        for (DispatchLine line : sent) {
            requireReserved(byId.get(line.getSalesOrderLineId()), line.getQuantity());
        }
        Map<UUID, ProductSummary> known = references.products(caller.organizationId(),
                sent.stream().map(DispatchLine::getProductId).toList());

        IssuedStock issued;
        try {
            issued = stock.issue(caller, new StockIssue(dispatch.key(), dispatch.getWarehouseId(), dispatch.getNumber(),
                    stockNote(dispatch, order), sent.stream().map(line -> new ReservedIssueLine(
                            byId.get(line.getSalesOrderLineId()).holder(), baseUnit(known, line),
                            line.getQuantity())).toList()));
        } catch (StockCommandRefusedException e) {
            throw new ResponseStatusException(e.reason() == StockCommandRefusedException.Reason.KEY_REUSED
                    ? HttpStatus.CONFLICT : HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
        }

        Instant now = now();
        for (DispatchLine line : sent) {
            byId.get(line.getSalesOrderLineId()).dispatch(line.getQuantity());
        }
        orderLines.saveAllAndFlush(ordered);
        order.dispatched(ordered.stream().allMatch(line -> line.open().signum() == 0), now);
        orders.saveAndFlush(order);
        dispatch.post(caller.id(), now, issued.postingDate(), issued.documentId());
        dispatch = dispatches.saveAndFlush(dispatch);
        audit.record(caller, "sales.dispatch.posted", target(dispatch),
                dispatch.getNumber() + " for " + order.getNumber());
        return response(caller, dispatch);
    }

    private Dispatch fill(AuthenticatedUser caller, Dispatch dispatch, SalesOrder order, DispatchRequest request) {
        UUID organizationId = caller.organizationId();
        List<SalesOrderLine> ordered = orderLines.findBySalesOrderIdOrderByLineNumber(order.getId());
        Map<Integer, SalesOrderLine> byNumber = ordered.stream()
                .collect(Collectors.toMap(SalesOrderLine::getLineNumber, Function.identity()));
        Map<UUID, ProductSummary> known = references.products(organizationId,
                ordered.stream().map(SalesOrderLine::getProductId).toList());
        Set<Integer> seen = new HashSet<>();
        List<SalesReferences.Line> checked = new ArrayList<>();
        for (DispatchLineRequest line : request.lines()) {
            SalesOrderLine orderLine = byNumber.get(line.orderLine());
            if (orderLine == null) {
                throw refused(order.getNumber() + " has no line " + line.orderLine() + ".");
            }
            if (!seen.add(line.orderLine())) {
                throw refused("Order line " + line.orderLine() + " is listed twice.");
            }
            requireReserved(orderLine, line.quantity());
            ProductSummary product = known.get(orderLine.getProductId());
            if (product == null) {
                throw refused("Order line " + line.orderLine() + ": the product no longer exists.");
            }
            checked.add(new SalesReferences.Line(product.id(), product.baseUnitId(), line.quantity()));
        }
        references.requireUsableLines(organizationId, checked);
        dispatch.describe(Texts.optional(request.carrierReference()), Texts.optional(request.note()), now());
        dispatch = dispatches.saveAndFlush(dispatch);
        lines.deleteByDispatchId(dispatch.getId());
        List<DispatchLine> replaced = new ArrayList<>();
        int number = 1;
        for (DispatchLineRequest line : request.lines()) {
            replaced.add(new DispatchLine(organizationId, dispatch.getId(), number++, byNumber.get(line.orderLine()),
                    line.quantity()));
        }
        lines.saveAllAndFlush(replaced);
        return dispatch;
    }

    /** Only reserved stock is dispatched. */
    private static void requireReserved(SalesOrderLine orderLine, BigDecimal quantity) {
        if (quantity.compareTo(orderLine.getReserved()) > 0) {
            throw refused("Order line " + orderLine.getLineNumber() + ": only "
                    + orderLine.getReserved().stripTrailingZeros().toPlainString()
                    + " is reserved, so no more can be dispatched.");
        }
    }

    private static UUID baseUnit(Map<UUID, ProductSummary> known, DispatchLine line) {
        ProductSummary product = known.get(line.getProductId());
        if (product == null) {
            throw refused("Line " + line.getLineNumber() + ": the product no longer exists.");
        }
        return product.baseUnitId();
    }

    private static String stockNote(Dispatch dispatch, SalesOrder order) {
        String note = "Dispatch " + dispatch.getNumber() + " of sales order " + order.getNumber();
        return dispatch.getCarrierReference() == null ? note + "."
                : note + ", carrier reference " + dispatch.getCarrierReference() + ".";
    }

    private Dispatch lock(AuthenticatedUser caller, UUID id) {
        return dispatches.lockByIdAndOrganizationId(id, caller.organizationId()).orElseThrow(DispatchService::notFound);
    }

    private static void requireDraft(Dispatch dispatch, String message) {
        if (dispatch.getStatus() != DispatchStatus.DRAFT) {
            throw conflict(message + " " + dispatch.getNumber() + " is "
                    + SalesOrderService.describe(dispatch.getStatus()) + ".");
        }
    }

    private static void requireDispatchable(SalesOrder order) {
        if (!SalesOrderService.RESERVING.contains(order.getStatus())) {
            throw conflict("Goods can be dispatched only for a confirmed order. " + order.getNumber() + " is "
                    + SalesOrderService.describe(order.getStatus()) + ".");
        }
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static SalesOrderSummary summary(SalesOrder order) {
        return new SalesOrderSummary(order.getId(), order.getNumber(), order.getStatus());
    }

    private DispatchResponse response(AuthenticatedUser caller, Dispatch dispatch) {
        UUID organizationId = caller.organizationId();
        SalesOrder order = orders.findByIdAndOrganizationId(dispatch.getSalesOrderId(), organizationId).orElseThrow();
        Map<UUID, SalesOrderLine> ordered = orderLines.findBySalesOrderIdOrderByLineNumber(order.getId()).stream()
                .collect(Collectors.toMap(SalesOrderLine::getId, Function.identity()));
        List<DispatchLine> current = lines.findByDispatchIdOrderByLineNumber(dispatch.getId());
        Map<UUID, ProductSummary> known = references.products(organizationId,
                current.stream().map(DispatchLine::getProductId).toList());
        List<DispatchLineResponse> described = current.stream().map(line -> {
            SalesOrderLine orderLine = ordered.get(line.getSalesOrderLineId());
            return new DispatchLineResponse(line.getLineNumber(), orderLine.getLineNumber(),
                    SalesReferences.product(known, line.getProductId()),
                    SalesReferences.baseUnit(known, line.getProductId()), line.getQuantity(),
                    orderLine.getBaseQuantity(), orderLine.getDispatched(), orderLine.getReserved());
        }).toList();
        CustomerReference customer = orderService.customerReferences(organizationId, List.of(order.getCustomerId()))
                .getOrDefault(order.getCustomerId(), new CustomerReference(order.getCustomerId(), null, null, false));
        return new DispatchResponse(dispatch.getId(), dispatch.getNumber(), dispatch.getStatus(), summary(order),
                customer, references.warehouse(organizationId, dispatch.getWarehouseId()),
                AddressView.of(order.getAddress()), dispatch.getCarrierReference(), dispatch.getNote(), described,
                dispatch.getCreatedAt(), dispatch.getUpdatedAt(), dispatch.getCreatedBy(), dispatch.getPostedAt(),
                dispatch.getPostedBy(), dispatch.getPostingDate(), dispatch.getStockDocumentId());
    }

    private static String target(Dispatch dispatch) {
        return "sales-dispatch:" + dispatch.getId();
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no such dispatch.");
    }
}
