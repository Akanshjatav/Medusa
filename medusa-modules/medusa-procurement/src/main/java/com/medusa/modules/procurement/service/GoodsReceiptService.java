package com.medusa.modules.procurement.service;

import com.medusa.contracts.events.EventOutbox;
import static com.medusa.modules.procurement.service.References.conflict;
import static com.medusa.modules.procurement.service.References.refused;

import com.medusa.contracts.audit.AuditRecorder;
import com.medusa.contracts.module.ConfigurationReader;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.inventory.api.ProductSummary;
import com.medusa.modules.inventory.api.ReceivedStock;
import com.medusa.modules.inventory.api.StockCommandRefusedException;
import com.medusa.modules.inventory.api.StockReceipt;
import com.medusa.modules.inventory.api.StockReceiptLine;
import com.medusa.modules.inventory.api.StockReceiving;
import com.medusa.modules.procurement.ProcurementModule;
import com.medusa.modules.procurement.api.GoodsReceiptPosted;
import com.medusa.modules.procurement.domain.GoodsReceiptStatus;
import com.medusa.modules.procurement.domain.PurchaseOrderStatus;
import com.medusa.modules.procurement.dto.GoodsReceiptLineRequest;
import com.medusa.modules.procurement.dto.GoodsReceiptLineResponse;
import com.medusa.modules.procurement.dto.GoodsReceiptListItem;
import com.medusa.modules.procurement.dto.GoodsReceiptRequest;
import com.medusa.modules.procurement.dto.GoodsReceiptResponse;
import com.medusa.modules.procurement.dto.OrderReference;
import com.medusa.modules.procurement.dto.PageResponse;
import com.medusa.modules.procurement.entity.GoodsReceipt;
import com.medusa.modules.procurement.entity.GoodsReceiptLine;
import com.medusa.modules.procurement.entity.PurchaseOrder;
import com.medusa.modules.procurement.entity.PurchaseOrderLine;
import com.medusa.modules.procurement.repository.GoodsReceiptLineRepository;
import com.medusa.modules.procurement.repository.GoodsReceiptRepository;
import com.medusa.modules.procurement.repository.NumberSequences;
import com.medusa.modules.procurement.repository.PurchaseOrderLineRepository;
import com.medusa.modules.procurement.repository.PurchaseOrderRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.ArrayList;
import java.util.EnumSet;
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
 * Goods receipts of purchase orders (decision 37). A draft changes nothing. Posting receives the
 * stock through {@link StockReceiving} in this service's transaction, adds the quantities to the
 * order lines and moves the order on, all or nothing. A receipt is posted at most once: the receipt
 * row is locked while posting, and Inventory keeps the receipt's key, so a repeated or simultaneous
 * post gives the same single stock document.
 */
@Service
public class GoodsReceiptService {

    static final String NUMBER_KIND = "GR";

    /** Names the business operation in Inventory's idempotency log (decision 35). */
    static final String KEY_PREFIX = "procurement.goods-receipt:";

    private static final Set<PurchaseOrderStatus> RECEIVABLE =
            EnumSet.of(PurchaseOrderStatus.ORDERED, PurchaseOrderStatus.PARTLY_RECEIVED);

    private final GoodsReceiptRepository receipts;
    private final GoodsReceiptLineRepository lines;
    private final PurchaseOrderRepository orders;
    private final PurchaseOrderLineRepository orderLines;
    private final NumberSequences numbers;
    private final References references;
    private final StockReceiving stock;
    private final ConfigurationReader configuration;
    private final AuditRecorder audit;
    private final ApplicationEventPublisher events;
    private final EventOutbox outbox;
    private final Clock clock;

    GoodsReceiptService(GoodsReceiptRepository receipts, GoodsReceiptLineRepository lines,
            PurchaseOrderRepository orders, PurchaseOrderLineRepository orderLines, NumberSequences numbers,
            References references, StockReceiving stock, ConfigurationReader configuration, AuditRecorder audit,
            ApplicationEventPublisher events, EventOutbox outbox, Clock clock) {
        this.receipts = receipts;
        this.lines = lines;
        this.orders = orders;
        this.orderLines = orderLines;
        this.numbers = numbers;
        this.references = references;
        this.stock = stock;
        this.configuration = configuration;
        this.audit = audit;
        this.events = events;
        this.outbox = outbox;
        this.clock = clock;
    }

    /** Searches the number and the delivery note. Each filter is left out when null. */
    @PreAuthorize("hasAuthority('" + ProcurementModule.READ + "')")
    @Transactional(readOnly = true)
    public PageResponse<GoodsReceiptListItem> list(AuthenticatedUser caller, int page, int size, String search,
            GoodsReceiptStatus status, UUID purchaseOrderId, Sort sort) {
        UUID organizationId = caller.organizationId();
        Page<GoodsReceipt> found = receipts.search(organizationId, status, purchaseOrderId,
                Texts.containing(search), PageRequest.of(page, size, sort));
        Map<UUID, PurchaseOrder> owners = new java.util.HashMap<>();
        return PageResponse.from(found, receipt -> {
            PurchaseOrder order = owners.computeIfAbsent(receipt.getPurchaseOrderId(),
                    id -> orders.findByIdAndOrganizationId(id, organizationId).orElseThrow());
            return new GoodsReceiptListItem(receipt.getId(), receipt.getNumber(), receipt.getStatus(),
                    reference(order), references.supplier(organizationId, order.getSupplierId()),
                    references.warehouse(organizationId, receipt.getWarehouseId()), receipt.getDeliveryNote(),
                    lines.findByGoodsReceiptIdOrderByLineNumber(receipt.getId()).size(), receipt.getCreatedAt(),
                    receipt.getCreatedBy(), receipt.getPostingDate());
        });
    }

    /** A receipt of another organization gives the same answer as one that does not exist. */
    @PreAuthorize("hasAuthority('" + ProcurementModule.READ + "')")
    @Transactional(readOnly = true)
    public GoodsReceiptResponse get(AuthenticatedUser caller, UUID id) {
        return response(caller, receipts.findByIdAndOrganizationId(id, caller.organizationId())
                .orElseThrow(GoodsReceiptService::notFound));
    }

    /** A draft receipt for an order sent to the supplier. Changes no stock yet. */
    @PreAuthorize("hasAuthority('" + ProcurementModule.RECEIVE + "')")
    @Transactional
    public GoodsReceiptResponse create(AuthenticatedUser caller, UUID purchaseOrderId, GoodsReceiptRequest request) {
        PurchaseOrder order = orders.findByIdAndOrganizationId(purchaseOrderId, caller.organizationId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "There is no such purchase order."));
        requireReceivable(order);
        GoodsReceipt receipt = new GoodsReceipt(caller.organizationId(),
                numbers.next(caller.organizationId(), NUMBER_KIND), order.getId(), order.getWarehouseId(), caller.id());
        receipt = fill(caller, receipt, order, request);
        audit.record(caller, "procurement.receipt.created", target(receipt),
                receipt.getNumber() + " for " + order.getNumber());
        return response(caller, receipt);
    }

    /** Only a draft can be changed. */
    @PreAuthorize("hasAuthority('" + ProcurementModule.RECEIVE + "')")
    @Transactional
    public GoodsReceiptResponse update(AuthenticatedUser caller, UUID id, GoodsReceiptRequest request) {
        GoodsReceipt receipt = lock(caller, id);
        requireDraft(receipt, "Only a draft receipt can be changed.");
        PurchaseOrder order = orders.findByIdAndOrganizationId(receipt.getPurchaseOrderId(), caller.organizationId())
                .orElseThrow();
        requireReceivable(order);
        receipt = fill(caller, receipt, order, request);
        audit.record(caller, "procurement.receipt.updated", target(receipt), receipt.getNumber());
        return response(caller, receipt);
    }

    @PreAuthorize("hasAuthority('" + ProcurementModule.RECEIVE + "')")
    @Transactional
    public GoodsReceiptResponse cancel(AuthenticatedUser caller, UUID id) {
        GoodsReceipt receipt = lock(caller, id);
        requireDraft(receipt, "Only a draft receipt can be cancelled.");
        receipt.cancel();
        audit.record(caller, "procurement.receipt.cancelled", target(receipt), receipt.getNumber());
        return response(caller, receipts.saveAndFlush(receipt));
    }

    /**
     * Receives the stock and adds the quantities to the order, in one transaction. Posting a receipt
     * that is already posted changes nothing and returns it, so a retry is always safe.
     */
    @PreAuthorize("hasAuthority('" + ProcurementModule.RECEIVE + "')")
    @Transactional
    public GoodsReceiptResponse post(AuthenticatedUser caller, UUID id) {
        GoodsReceipt receipt = lock(caller, id);
        if (receipt.getStatus() == GoodsReceiptStatus.POSTED) {
            return response(caller, receipt);
        }
        requireDraft(receipt, "Only a draft receipt can be posted.");
        PurchaseOrder order = orders.lockByIdAndOrganizationId(receipt.getPurchaseOrderId(), caller.organizationId())
                .orElseThrow();
        requireReceivable(order);
        List<GoodsReceiptLine> received = lines.findByGoodsReceiptIdOrderByLineNumber(receipt.getId());
        List<PurchaseOrderLine> ordered = orderLines.findByPurchaseOrderIdOrderByLineNumber(order.getId());
        Map<UUID, PurchaseOrderLine> byId = ordered.stream()
                .collect(Collectors.toMap(PurchaseOrderLine::getId, Function.identity()));
        BigDecimal tolerance = tolerance(caller);
        for (GoodsReceiptLine line : received) {
            requireWithinOrder(byId.get(line.getPurchaseOrderLineId()), line.getQuantity(), tolerance);
        }

        ReceivedStock posted;
        try {
            posted = stock.receive(caller, new StockReceipt(KEY_PREFIX + receipt.getId(), receipt.getWarehouseId(),
                    receipt.getNumber(), stockNote(receipt, order),
                    received.stream().map(line -> new StockReceiptLine(line.getProductId(), line.getUnitId(),
                            line.getQuantity())).toList()));
        } catch (StockCommandRefusedException e) {
            throw new ResponseStatusException(e.reason() == StockCommandRefusedException.Reason.KEY_REUSED
                    ? HttpStatus.CONFLICT : HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
        }

        for (GoodsReceiptLine line : received) {
            byId.get(line.getPurchaseOrderLineId()).receive(line.getQuantity());
        }
        orderLines.saveAllAndFlush(ordered);
        order.received(ordered.stream().allMatch(line -> line.getReceivedQuantity().compareTo(line.getQuantity()) >= 0));
        orders.saveAndFlush(order);
        receipt.post(caller.id(), clock.instant(), posted.postingDate(), posted.documentId());
        receipt = receipts.saveAndFlush(receipt);
        // Quality, when active, holds goods that must be inspected, in this transaction (decision 46).
        GoodsReceiptPosted event = new GoodsReceiptPosted(caller, receipt.getId(), receipt.getNumber(), order.getNumber(),
                receipt.getWarehouseId(), posted.documentId(), received.stream()
                        .map(line -> new GoodsReceiptPosted.Line(line.getId(), line.getProductId(), line.getUnitId(),
                                line.getQuantity())).toList());
        events.publishEvent(event);
        outbox.publish(caller.organizationId(), GoodsReceiptPosted.OUTBOX_TYPE, event.recorded());
        audit.record(caller, "procurement.receipt.posted", target(receipt),
                receipt.getNumber() + " for " + order.getNumber());
        return response(caller, receipt);
    }

    private GoodsReceipt fill(AuthenticatedUser caller, GoodsReceipt receipt, PurchaseOrder order,
            GoodsReceiptRequest request) {
        UUID organizationId = caller.organizationId();
        List<PurchaseOrderLine> ordered = orderLines.findByPurchaseOrderIdOrderByLineNumber(order.getId());
        Map<Integer, PurchaseOrderLine> byNumber = ordered.stream()
                .collect(Collectors.toMap(PurchaseOrderLine::getLineNumber, Function.identity()));
        BigDecimal tolerance = tolerance(caller);
        Set<Integer> seen = new HashSet<>();
        List<References.Line> checked = new ArrayList<>();
        for (GoodsReceiptLineRequest line : request.lines()) {
            PurchaseOrderLine orderLine = byNumber.get(line.orderLine());
            if (orderLine == null) {
                throw refused(order.getNumber() + " has no line " + line.orderLine() + ".");
            }
            if (!seen.add(line.orderLine())) {
                throw refused("Order line " + line.orderLine() + " is listed twice.");
            }
            requireWithinOrder(orderLine, line.quantity(), tolerance);
            checked.add(new References.Line(orderLine.getProductId(), orderLine.getUnitId(), line.quantity()));
        }
        references.requireUsableLines(organizationId, checked);
        receipt.describe(Texts.optional(request.deliveryNote()), Texts.optional(request.note()));
        receipt = receipts.saveAndFlush(receipt);
        lines.deleteByGoodsReceiptId(receipt.getId());
        List<GoodsReceiptLine> replaced = new ArrayList<>();
        int number = 1;
        for (GoodsReceiptLineRequest line : request.lines()) {
            replaced.add(new GoodsReceiptLine(organizationId, receipt.getId(), number++,
                    byNumber.get(line.orderLine()), line.quantity()));
        }
        lines.saveAll(replaced);
        return receipt;
    }

    /** No more than ordered, plus the allowed percentage, counting posted receipts only. */
    private static void requireWithinOrder(PurchaseOrderLine orderLine, BigDecimal quantity, BigDecimal tolerance) {
        BigDecimal allowed = orderLine.getQuantity().multiply(BigDecimal.ONE.add(tolerance));
        BigDecimal open = allowed.subtract(orderLine.getReceivedQuantity());
        if (quantity.compareTo(open) > 0) {
            throw refused("Order line " + orderLine.getLineNumber() + ": at most "
                    + open.max(BigDecimal.ZERO).stripTrailingZeros().toPlainString() + " more can be received.");
        }
    }

    /** As a fraction, such as 0.05 for 5 percent. */
    private BigDecimal tolerance(AuthenticatedUser caller) {
        return BigDecimal.valueOf(configuration.getLong(ProcurementModule.OVER_RECEIPT_PERCENT,
                caller.organizationId())).movePointLeft(2);
    }

    private static String stockNote(GoodsReceipt receipt, PurchaseOrder order) {
        String note = "Goods receipt " + receipt.getNumber() + " of purchase order " + order.getNumber();
        return receipt.getDeliveryNote() == null ? note + "." : note + ", delivery note " + receipt.getDeliveryNote() + ".";
    }

    private GoodsReceipt lock(AuthenticatedUser caller, UUID id) {
        return receipts.lockByIdAndOrganizationId(id, caller.organizationId()).orElseThrow(GoodsReceiptService::notFound);
    }

    private static void requireDraft(GoodsReceipt receipt, String message) {
        if (receipt.getStatus() != GoodsReceiptStatus.DRAFT) {
            throw conflict(message + " " + receipt.getNumber() + " is "
                    + PurchaseOrderService.describe(receipt.getStatus()) + ".");
        }
    }

    private static void requireReceivable(PurchaseOrder order) {
        if (!RECEIVABLE.contains(order.getStatus())) {
            throw conflict("Goods can be received only for an order sent to the supplier. " + order.getNumber()
                    + " is " + PurchaseOrderService.describe(order.getStatus()) + ".");
        }
    }

    private GoodsReceiptResponse response(AuthenticatedUser caller, GoodsReceipt receipt) {
        UUID organizationId = caller.organizationId();
        PurchaseOrder order = orders.findByIdAndOrganizationId(receipt.getPurchaseOrderId(), organizationId)
                .orElseThrow();
        Map<UUID, PurchaseOrderLine> ordered = orderLines.findByPurchaseOrderIdOrderByLineNumber(order.getId())
                .stream().collect(Collectors.toMap(PurchaseOrderLine::getId, Function.identity()));
        List<GoodsReceiptLine> current = lines.findByGoodsReceiptIdOrderByLineNumber(receipt.getId());
        Map<UUID, ProductSummary> known = references.products(organizationId,
                current.stream().map(GoodsReceiptLine::getProductId).toList());
        List<GoodsReceiptLineResponse> described = current.stream().map(line -> {
            PurchaseOrderLine orderLine = ordered.get(line.getPurchaseOrderLineId());
            return new GoodsReceiptLineResponse(line.getLineNumber(), orderLine.getLineNumber(),
                    References.product(known, line.getProductId()),
                    References.unit(known, line.getProductId(), line.getUnitId()), line.getQuantity(),
                    orderLine.getQuantity(), orderLine.getReceivedQuantity());
        }).toList();
        return new GoodsReceiptResponse(receipt.getId(), receipt.getNumber(), receipt.getStatus(), reference(order),
                references.supplier(organizationId, order.getSupplierId()),
                references.warehouse(organizationId, receipt.getWarehouseId()), receipt.getDeliveryNote(),
                receipt.getNote(), described, receipt.getCreatedAt(), receipt.getUpdatedAt(), receipt.getCreatedBy(),
                receipt.getPostedAt(), receipt.getPostedBy(), receipt.getPostingDate(), receipt.getStockDocumentId());
    }

    private static OrderReference reference(PurchaseOrder order) {
        return new OrderReference(order.getId(), order.getNumber(), order.getStatus());
    }

    private static String target(GoodsReceipt receipt) {
        return "goods-receipt:" + receipt.getId();
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no such goods receipt.");
    }
}
