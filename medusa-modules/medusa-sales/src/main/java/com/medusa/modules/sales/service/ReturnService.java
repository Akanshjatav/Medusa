package com.medusa.modules.sales.service;

import com.medusa.contracts.events.EventOutbox;
import static com.medusa.modules.sales.service.SalesReferences.conflict;
import static com.medusa.modules.sales.service.SalesReferences.refused;

import com.medusa.contracts.audit.AuditRecorder;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.inventory.api.ProductSummary;
import com.medusa.modules.inventory.api.ReceivedStock;
import com.medusa.modules.inventory.api.StockCommandRefusedException;
import com.medusa.modules.inventory.api.StockReceipt;
import com.medusa.modules.inventory.api.StockReceiptLine;
import com.medusa.modules.inventory.api.StockReceiving;
import com.medusa.modules.sales.SalesModule;
import com.medusa.modules.sales.api.ReturnPosted;
import com.medusa.modules.sales.domain.ReturnStatus;
import com.medusa.modules.sales.domain.SalesOrderStatus;
import com.medusa.modules.sales.dto.CustomerReference;
import com.medusa.modules.sales.dto.PageResponse;
import com.medusa.modules.sales.dto.ReturnLineRequest;
import com.medusa.modules.sales.dto.ReturnLineResponse;
import com.medusa.modules.sales.dto.ReturnListItem;
import com.medusa.modules.sales.dto.ReturnRequest;
import com.medusa.modules.sales.dto.ReturnResponse;
import com.medusa.modules.sales.dto.SalesOrderSummary;
import com.medusa.modules.sales.entity.CustomerReturn;
import com.medusa.modules.sales.entity.CustomerReturnLine;
import com.medusa.modules.sales.entity.SalesOrder;
import com.medusa.modules.sales.entity.SalesOrderLine;
import com.medusa.modules.sales.repository.CustomerReturnLineRepository;
import com.medusa.modules.sales.repository.CustomerReturnRepository;
import com.medusa.modules.sales.repository.SalesNumberSequences;
import com.medusa.modules.sales.repository.SalesOrderLineRepository;
import com.medusa.modules.sales.repository.SalesOrderRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Customer returns of dispatched goods (decision 42). A draft changes nothing. Posting receives the
 * stock back through {@link StockReceiving} in this service's transaction and adds the quantities
 * to the order lines, all or nothing. A return is posted at most once: the return and its order
 * are locked while posting, and Inventory keeps the return's key.
 */
@Service
public class ReturnService {

    static final String NUMBER_KIND = "RT";

    private static final Set<SalesOrderStatus> RETURNABLE = EnumSet.of(SalesOrderStatus.PARTLY_DISPATCHED,
            SalesOrderStatus.DISPATCHED, SalesOrderStatus.CLOSED);

    private final CustomerReturnRepository returns;
    private final CustomerReturnLineRepository lines;
    private final SalesOrderRepository orders;
    private final SalesOrderLineRepository orderLines;
    private final SalesOrderService orderService;
    private final SalesNumberSequences numbers;
    private final SalesReferences references;
    private final StockReceiving stock;
    private final AuditRecorder audit;
    private final ApplicationEventPublisher events;
    private final EventOutbox outbox;
    private final Clock clock;

    ReturnService(CustomerReturnRepository returns, CustomerReturnLineRepository lines, SalesOrderRepository orders,
            SalesOrderLineRepository orderLines, SalesOrderService orderService, SalesNumberSequences numbers,
            SalesReferences references, StockReceiving stock, AuditRecorder audit, ApplicationEventPublisher events, EventOutbox outbox,
            Clock clock) {
        this.returns = returns;
        this.lines = lines;
        this.orders = orders;
        this.orderLines = orderLines;
        this.orderService = orderService;
        this.numbers = numbers;
        this.references = references;
        this.stock = stock;
        this.audit = audit;
        this.events = events;
        this.outbox = outbox;
        this.clock = clock;
    }

    /** Searches the number and the customer's reference. Each filter is left out when null. */
    @PreAuthorize("hasAuthority('" + SalesModule.ORDER_READ + "')")
    @Transactional(readOnly = true)
    public PageResponse<ReturnListItem> list(AuthenticatedUser caller, int page, int size, String search,
            ReturnStatus status, UUID salesOrderId, Sort sort) {
        UUID organizationId = caller.organizationId();
        Page<CustomerReturn> found = returns.search(organizationId, status, salesOrderId, Texts.containing(search),
                PageRequest.of(page, size, sort));
        Map<UUID, SalesOrder> owners = new HashMap<>();
        for (CustomerReturn customerReturn : found) {
            owners.computeIfAbsent(customerReturn.getSalesOrderId(),
                    id -> orders.findByIdAndOrganizationId(id, organizationId).orElseThrow());
        }
        Map<UUID, CustomerReference> customers = orderService.customerReferences(organizationId,
                owners.values().stream().map(SalesOrder::getCustomerId).toList());
        return PageResponse.from(found, customerReturn -> {
            SalesOrder order = owners.get(customerReturn.getSalesOrderId());
            return new ReturnListItem(customerReturn.getId(), customerReturn.getNumber(), customerReturn.getStatus(),
                    summary(order), customers.get(order.getCustomerId()),
                    references.warehouse(organizationId, customerReturn.getWarehouseId()), customerReturn.getReason(),
                    customerReturn.getCustomerReference(),
                    lines.findByReturnIdOrderByLineNumber(customerReturn.getId()).size(),
                    customerReturn.getCreatedAt(), customerReturn.getPostingDate());
        });
    }

    /** A return of another organization gives the same answer as one that does not exist. */
    @PreAuthorize("hasAuthority('" + SalesModule.ORDER_READ + "')")
    @Transactional(readOnly = true)
    public ReturnResponse get(AuthenticatedUser caller, UUID id) {
        return response(caller, returns.findByIdAndOrganizationId(id, caller.organizationId())
                .orElseThrow(ReturnService::notFound));
    }

    /** A draft return of goods dispatched for the order. Receives nothing yet. */
    @PreAuthorize("hasAuthority('" + SalesModule.RETURN + "')")
    @Transactional
    public ReturnResponse create(AuthenticatedUser caller, UUID salesOrderId, ReturnRequest request) {
        SalesOrder order = orders.findByIdAndOrganizationId(salesOrderId, caller.organizationId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no such sales order."));
        requireReturnable(order);
        CustomerReturn customerReturn = new CustomerReturn(caller.organizationId(),
                numbers.next(caller.organizationId(), NUMBER_KIND), order.getId(), order.getWarehouseId(), caller.id());
        customerReturn = fill(caller, customerReturn, order, request);
        audit.record(caller, "sales.return.created", target(customerReturn),
                customerReturn.getNumber() + " for " + order.getNumber());
        return response(caller, customerReturn);
    }

    /** Only a draft can be changed. */
    @PreAuthorize("hasAuthority('" + SalesModule.RETURN + "')")
    @Transactional
    public ReturnResponse update(AuthenticatedUser caller, UUID id, ReturnRequest request) {
        CustomerReturn customerReturn = lock(caller, id);
        requireDraft(customerReturn, "Only a draft return can be changed.");
        SalesOrder order = orders.findByIdAndOrganizationId(customerReturn.getSalesOrderId(), caller.organizationId())
                .orElseThrow();
        customerReturn = fill(caller, customerReturn, order, request);
        audit.record(caller, "sales.return.updated", target(customerReturn), customerReturn.getNumber());
        return response(caller, customerReturn);
    }

    @PreAuthorize("hasAuthority('" + SalesModule.RETURN + "')")
    @Transactional
    public ReturnResponse cancel(AuthenticatedUser caller, UUID id) {
        CustomerReturn customerReturn = lock(caller, id);
        requireDraft(customerReturn, "Only a draft return can be cancelled.");
        customerReturn.cancel(now());
        audit.record(caller, "sales.return.cancelled", target(customerReturn), customerReturn.getNumber());
        return response(caller, returns.saveAndFlush(customerReturn));
    }

    /**
     * Receives the goods back into the order's warehouse and adds the quantities to the order, in
     * one transaction. Posting a return that is already posted changes nothing and returns it.
     */
    @PreAuthorize("hasAuthority('" + SalesModule.RETURN + "')")
    @Transactional
    public ReturnResponse post(AuthenticatedUser caller, UUID id) {
        CustomerReturn customerReturn = lock(caller, id);
        if (customerReturn.getStatus() == ReturnStatus.POSTED) {
            return response(caller, customerReturn);
        }
        requireDraft(customerReturn, "Only a draft return can be posted.");
        SalesOrder order = orders.lockByIdAndOrganizationId(customerReturn.getSalesOrderId(), caller.organizationId())
                .orElseThrow();
        requireReturnable(order);
        List<CustomerReturnLine> received = lines.findByReturnIdOrderByLineNumber(customerReturn.getId());
        List<SalesOrderLine> ordered = orderLines.findBySalesOrderIdOrderByLineNumber(order.getId());
        Map<UUID, SalesOrderLine> byId = ordered.stream()
                .collect(Collectors.toMap(SalesOrderLine::getId, Function.identity()));
        for (CustomerReturnLine line : received) {
            requireReturnable(byId.get(line.getSalesOrderLineId()), line.getQuantity());
        }
        Map<UUID, ProductSummary> known = references.products(caller.organizationId(),
                received.stream().map(CustomerReturnLine::getProductId).toList());

        ReceivedStock posted;
        try {
            posted = stock.receive(caller, new StockReceipt(customerReturn.key(), customerReturn.getWarehouseId(),
                    customerReturn.getNumber(), stockNote(customerReturn, order),
                    received.stream().map(line -> new StockReceiptLine(line.getProductId(), baseUnit(known, line),
                            line.getQuantity())).toList()));
        } catch (StockCommandRefusedException e) {
            throw new ResponseStatusException(e.reason() == StockCommandRefusedException.Reason.KEY_REUSED
                    ? HttpStatus.CONFLICT : HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
        }

        Instant now = now();
        for (CustomerReturnLine line : received) {
            byId.get(line.getSalesOrderLineId()).returned(line.getQuantity());
        }
        orderLines.saveAllAndFlush(ordered);
        order.touch(now);
        orders.saveAndFlush(order);
        customerReturn.post(caller.id(), now, posted.postingDate(), posted.documentId());
        customerReturn = returns.saveAndFlush(customerReturn);
        // Quality, when active, holds the goods for inspection in this transaction (decision 45).
        ReturnPosted event = new ReturnPosted(caller, customerReturn.getId(), customerReturn.getNumber(),
                order.getNumber(), customerReturn.getWarehouseId(), posted.documentId(),
                received.stream().map(line -> new ReturnPosted.Line(line.getId(), line.getProductId(),
                        baseUnit(known, line), line.getQuantity())).toList());
        events.publishEvent(event);
        outbox.publish(caller.organizationId(), ReturnPosted.OUTBOX_TYPE, event.recorded());
        audit.record(caller, "sales.return.posted", target(customerReturn),
                customerReturn.getNumber() + " for " + order.getNumber());
        return response(caller, customerReturn);
    }

    private CustomerReturn fill(AuthenticatedUser caller, CustomerReturn customerReturn, SalesOrder order,
            ReturnRequest request) {
        UUID organizationId = caller.organizationId();
        List<SalesOrderLine> ordered = orderLines.findBySalesOrderIdOrderByLineNumber(order.getId());
        Map<Integer, SalesOrderLine> byNumber = ordered.stream()
                .collect(Collectors.toMap(SalesOrderLine::getLineNumber, Function.identity()));
        Map<UUID, ProductSummary> known = references.products(organizationId,
                ordered.stream().map(SalesOrderLine::getProductId).toList());
        Set<Integer> seen = new HashSet<>();
        for (ReturnLineRequest line : request.lines()) {
            SalesOrderLine orderLine = byNumber.get(line.orderLine());
            if (orderLine == null) {
                throw refused(order.getNumber() + " has no line " + line.orderLine() + ".");
            }
            if (!seen.add(line.orderLine())) {
                throw refused("Order line " + line.orderLine() + " is listed twice.");
            }
            requireReturnable(orderLine, line.quantity());
            ProductSummary product = known.get(orderLine.getProductId());
            if (product == null) {
                throw refused("Order line " + line.orderLine() + ": the product no longer exists.");
            }
            int places = product.unit(product.baseUnitId()).map(unit -> unit.decimalPlaces()).orElse(4);
            if (line.quantity().stripTrailingZeros().scale() > places) {
                throw refused("Order line " + line.orderLine() + ": the quantity may have at most " + places
                        + " decimals.");
            }
        }
        customerReturn.describe(Texts.optional(request.reason()), Texts.optional(request.customerReference()),
                Texts.optional(request.note()), now());
        customerReturn = returns.saveAndFlush(customerReturn);
        lines.deleteByReturnId(customerReturn.getId());
        List<CustomerReturnLine> replaced = new ArrayList<>();
        int number = 1;
        for (ReturnLineRequest line : request.lines()) {
            replaced.add(new CustomerReturnLine(organizationId, customerReturn.getId(), number++,
                    byNumber.get(line.orderLine()), line.quantity()));
        }
        lines.saveAllAndFlush(replaced);
        return customerReturn;
    }

    /** Never more back than was dispatched, counting posted returns. */
    private static void requireReturnable(SalesOrderLine orderLine, BigDecimal quantity) {
        if (quantity.compareTo(orderLine.returnable()) > 0) {
            throw refused("Order line " + orderLine.getLineNumber() + ": only "
                    + orderLine.returnable().stripTrailingZeros().toPlainString()
                    + " was dispatched and not yet returned.");
        }
    }

    private static UUID baseUnit(Map<UUID, ProductSummary> known, CustomerReturnLine line) {
        ProductSummary product = known.get(line.getProductId());
        if (product == null) {
            throw refused("Line " + line.getLineNumber() + ": the product no longer exists.");
        }
        return product.baseUnitId();
    }

    private static String stockNote(CustomerReturn customerReturn, SalesOrder order) {
        return "Customer return " + customerReturn.getNumber() + " of sales order " + order.getNumber() + ": "
                + customerReturn.getReason();
    }

    private CustomerReturn lock(AuthenticatedUser caller, UUID id) {
        return returns.lockByIdAndOrganizationId(id, caller.organizationId()).orElseThrow(ReturnService::notFound);
    }

    private static void requireDraft(CustomerReturn customerReturn, String message) {
        if (customerReturn.getStatus() != ReturnStatus.DRAFT) {
            throw conflict(message + " " + customerReturn.getNumber() + " is "
                    + SalesOrderService.describe(customerReturn.getStatus()) + ".");
        }
    }

    private static void requireReturnable(SalesOrder order) {
        if (!RETURNABLE.contains(order.getStatus())) {
            throw conflict("Goods can be returned only for an order with goods dispatched. " + order.getNumber()
                    + " is " + SalesOrderService.describe(order.getStatus()) + ".");
        }
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static SalesOrderSummary summary(SalesOrder order) {
        return new SalesOrderSummary(order.getId(), order.getNumber(), order.getStatus());
    }

    private ReturnResponse response(AuthenticatedUser caller, CustomerReturn customerReturn) {
        UUID organizationId = caller.organizationId();
        SalesOrder order = orders.findByIdAndOrganizationId(customerReturn.getSalesOrderId(), organizationId)
                .orElseThrow();
        Map<UUID, SalesOrderLine> ordered = orderLines.findBySalesOrderIdOrderByLineNumber(order.getId()).stream()
                .collect(Collectors.toMap(SalesOrderLine::getId, Function.identity()));
        List<CustomerReturnLine> current = lines.findByReturnIdOrderByLineNumber(customerReturn.getId());
        Map<UUID, ProductSummary> known = references.products(organizationId,
                current.stream().map(CustomerReturnLine::getProductId).toList());
        List<ReturnLineResponse> described = current.stream().map(line -> {
            SalesOrderLine orderLine = ordered.get(line.getSalesOrderLineId());
            return new ReturnLineResponse(line.getLineNumber(), orderLine.getLineNumber(),
                    SalesReferences.product(known, line.getProductId()),
                    SalesReferences.baseUnit(known, line.getProductId()), line.getQuantity(),
                    orderLine.getDispatched(), orderLine.getReturned());
        }).toList();
        CustomerReference customer = orderService.customerReferences(organizationId, List.of(order.getCustomerId()))
                .getOrDefault(order.getCustomerId(), new CustomerReference(order.getCustomerId(), null, null, false));
        return new ReturnResponse(customerReturn.getId(), customerReturn.getNumber(), customerReturn.getStatus(),
                summary(order), customer, references.warehouse(organizationId, customerReturn.getWarehouseId()),
                customerReturn.getReason(), customerReturn.getCustomerReference(), customerReturn.getNote(), described,
                customerReturn.getCreatedAt(), customerReturn.getUpdatedAt(), customerReturn.getCreatedBy(),
                customerReturn.getPostedAt(), customerReturn.getPostedBy(), customerReturn.getPostingDate(),
                customerReturn.getStockDocumentId());
    }

    private static String target(CustomerReturn customerReturn) {
        return "sales-return:" + customerReturn.getId();
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no such return.");
    }
}
