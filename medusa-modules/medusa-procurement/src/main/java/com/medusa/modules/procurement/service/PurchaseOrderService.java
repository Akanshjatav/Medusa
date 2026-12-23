package com.medusa.modules.procurement.service;

import static com.medusa.modules.procurement.service.References.conflict;
import static com.medusa.modules.procurement.service.References.refused;

import com.medusa.contracts.audit.AuditRecorder;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.inventory.api.ProductSummary;
import com.medusa.modules.procurement.ProcurementModule;
import com.medusa.modules.procurement.approval.ApprovalPolicy.Decision;
import com.medusa.modules.procurement.approval.ApprovalSubject;
import com.medusa.modules.procurement.approval.Approvals;
import com.medusa.modules.procurement.approval.OrderApprovalFlow;
import com.medusa.modules.procurement.approval.OrderRules;
import com.medusa.modules.workflow.api.ApprovalInstance;
import com.medusa.modules.workflow.api.ApprovalOutcome;
import com.medusa.modules.workflow.api.ApprovalStatus;
import com.medusa.modules.procurement.domain.PurchaseOrderStatus;
import com.medusa.modules.procurement.dto.DecisionRequest;
import com.medusa.modules.procurement.dto.OrderLineRequest;
import com.medusa.modules.procurement.dto.OrderLineResponse;
import com.medusa.modules.procurement.dto.PageResponse;
import com.medusa.modules.procurement.dto.PurchaseOrderListItem;
import com.medusa.modules.procurement.dto.PurchaseOrderRequest;
import com.medusa.modules.procurement.dto.PurchaseOrderResponse;
import com.medusa.modules.procurement.dto.RequisitionReference;
import com.medusa.modules.procurement.entity.PurchaseOrder;
import com.medusa.modules.procurement.entity.PurchaseOrderLine;
import com.medusa.modules.procurement.entity.Requisition;
import com.medusa.modules.procurement.entity.RequisitionLine;
import com.medusa.modules.procurement.repository.NumberSequences;
import com.medusa.modules.procurement.repository.PurchaseOrderLineRepository;
import com.medusa.modules.procurement.repository.PurchaseOrderRepository;
import com.medusa.modules.procurement.repository.RequisitionRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Purchase orders: draft, submitted, approved or rejected, ordered, closed or cancelled. No step
 * changes stock; only posted goods receipts do (decision 36).
 */
@Service
public class PurchaseOrderService {

    static final String NUMBER_KIND = "PO";

    private static final Set<PurchaseOrderStatus> REOPENABLE =
            EnumSet.of(PurchaseOrderStatus.SUBMITTED, PurchaseOrderStatus.REJECTED);
    private static final Set<PurchaseOrderStatus> CANCELLABLE = EnumSet.of(PurchaseOrderStatus.DRAFT,
            PurchaseOrderStatus.SUBMITTED, PurchaseOrderStatus.APPROVED, PurchaseOrderStatus.REJECTED,
            PurchaseOrderStatus.ORDERED);
    private static final Set<PurchaseOrderStatus> CLOSABLE =
            EnumSet.of(PurchaseOrderStatus.ORDERED, PurchaseOrderStatus.PARTLY_RECEIVED);

    private final PurchaseOrderRepository orders;
    private final PurchaseOrderLineRepository lines;
    private final RequisitionRepository requisitions;
    private final NumberSequences numbers;
    private final References references;
    private final Approvals approvals;
    private final OrderApprovalFlow flow;
    private final OrderRules orderRules;
    private final AuditRecorder audit;
    private final Clock clock;

    PurchaseOrderService(PurchaseOrderRepository orders, PurchaseOrderLineRepository lines,
            RequisitionRepository requisitions, NumberSequences numbers, References references, Approvals approvals,
            OrderApprovalFlow flow, OrderRules orderRules, AuditRecorder audit, Clock clock) {
        this.orders = orders;
        this.lines = lines;
        this.requisitions = requisitions;
        this.numbers = numbers;
        this.references = references;
        this.approvals = approvals;
        this.flow = flow;
        this.orderRules = orderRules;
        this.audit = audit;
        this.clock = clock;
    }

    /** Searches the number and the supplier's reference. Each filter is left out when null. */
    @PreAuthorize("hasAuthority('" + ProcurementModule.READ + "')")
    @Transactional(readOnly = true)
    public PageResponse<PurchaseOrderListItem> list(AuthenticatedUser caller, int page, int size, String search,
            PurchaseOrderStatus status, UUID supplierId, UUID warehouseId, Sort sort) {
        UUID organizationId = caller.organizationId();
        Page<PurchaseOrder> found = orders.search(organizationId, status, supplierId, warehouseId,
                Texts.containing(search), PageRequest.of(page, size, sort));
        return PageResponse.from(found, order -> new PurchaseOrderListItem(order.getId(), order.getNumber(),
                order.getStatus(), references.supplier(organizationId, order.getSupplierId()),
                references.warehouse(organizationId, order.getWarehouseId()), order.getCurrency(),
                total(order, lines.findByPurchaseOrderIdOrderByLineNumber(order.getId())), order.getExpectedOn(),
                order.getSupplierReference(), order.getCreatedAt(), order.getCreatedBy()));
    }

    /** An order of another organization gives the same answer as one that does not exist. */
    @PreAuthorize("hasAuthority('" + ProcurementModule.READ + "')")
    @Transactional(readOnly = true)
    public PurchaseOrderResponse get(AuthenticatedUser caller, UUID id) {
        return response(caller, orders.findByIdAndOrganizationId(id, caller.organizationId())
                .orElseThrow(PurchaseOrderService::notFound));
    }

    @PreAuthorize("hasAuthority('" + ProcurementModule.MANAGE + "')")
    @Transactional
    public PurchaseOrderResponse create(AuthenticatedUser caller, PurchaseOrderRequest request) {
        PurchaseOrder order = new PurchaseOrder(caller.organizationId(),
                numbers.next(caller.organizationId(), NUMBER_KIND), caller.id(), null);
        order = fill(caller, order, request);
        audit.record(caller, "procurement.order.created", target(order), order.getNumber());
        return response(caller, order);
    }

    /** Only a draft can be changed. */
    @PreAuthorize("hasAuthority('" + ProcurementModule.MANAGE + "')")
    @Transactional
    public PurchaseOrderResponse update(AuthenticatedUser caller, UUID id, PurchaseOrderRequest request) {
        PurchaseOrder order = lock(caller, id);
        requireStatus(order, EnumSet.of(PurchaseOrderStatus.DRAFT), "Only a draft order can be changed.");
        order = fill(caller, order, request);
        audit.record(caller, "procurement.order.updated", target(order), order.getNumber());
        return response(caller, order);
    }

    /**
     * Makes a draft order of an approved requisition, with its warehouse and lines and no prices yet.
     * Called by {@link RequisitionService}, in its transaction, with the requisition locked.
     */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    PurchaseOrder createFromRequisition(AuthenticatedUser caller, Requisition requisition,
            List<RequisitionLine> requested, UUID supplierId, String currency) {
        UUID organizationId = caller.organizationId();
        references.requireActiveSupplier(organizationId, supplierId);
        PurchaseOrder order = new PurchaseOrder(organizationId, numbers.next(organizationId, NUMBER_KIND),
                caller.id(), requisition.getId());
        order.describe(supplierId, requisition.getWarehouseId(), references.currency(organizationId, currency),
                null, null, "From requisition " + requisition.getNumber() + ".");
        order = orders.saveAndFlush(order);
        List<PurchaseOrderLine> copied = new ArrayList<>();
        for (RequisitionLine line : requested) {
            copied.add(new PurchaseOrderLine(organizationId, order.getId(), line.getLineNumber(),
                    line.getProductId(), line.getUnitId(), line.getQuantity(), null, line.getNote()));
        }
        lines.saveAll(copied);
        audit.record(caller, "procurement.order.created", target(order),
                order.getNumber() + " from requisition " + requisition.getNumber());
        return order;
    }

    /** Needs a price on every line, and an active supplier, warehouse and products. */
    @PreAuthorize("hasAuthority('" + ProcurementModule.MANAGE + "')")
    @Transactional
    public PurchaseOrderResponse submit(AuthenticatedUser caller, UUID id) {
        PurchaseOrder order = lock(caller, id);
        requireStatus(order, EnumSet.of(PurchaseOrderStatus.DRAFT), "Only a draft order can be submitted.");
        List<PurchaseOrderLine> current = lines.findByPurchaseOrderIdOrderByLineNumber(order.getId());
        if (current.isEmpty()) {
            throw refused("An order needs at least one line.");
        }
        for (PurchaseOrderLine line : current) {
            if (line.getUnitPrice() == null) {
                throw refused("Line " + line.getLineNumber() + ": enter a price before submitting.");
            }
        }
        requireUsable(caller, order, current);
        Map<String, Object> facts = facts(order, current);
        orderRules.checkSubmit(caller.organizationId(), facts);
        order.submit(caller.id(), clock.instant());
        audit.record(caller, "procurement.order.submitted", target(order), order.getNumber());
        order = orders.saveAndFlush(order);
        if (flow.applies(caller.organizationId())) {
            ApprovalInstance approval = flow.start(caller, order.getId(), order.getNumber(), facts);
            if (approval.status() == ApprovalStatus.APPROVED) {
                // No step of the flow applies to this order: the flow approves it without anyone.
                order.decide(true, null, clock.instant(), "Approved by the flow " + approval.definitionKey()
                        + ": no step applies.");
                audit.record(caller, "procurement.order.approved", target(order), order.getNumber() + " by the flow");
                order = orders.saveAndFlush(order);
            }
        }
        return response(caller, order);
    }

    /**
     * Applies a decision of the order's flow (decision 52). Runs in the decision's transaction: when
     * it refuses, the decision is not saved. The approval policies still apply to the person who
     * decided; a rejection because a step's due time passed has no person.
     */
    @Transactional
    public void decided(ApprovalOutcome outcome) {
        PurchaseOrder order = orders.lockByIdAndOrganizationId(outcome.subjectId(), outcome.organizationId())
                .orElseThrow(PurchaseOrderService::notFound);
        requireStatus(order, EnumSet.of(PurchaseOrderStatus.SUBMITTED), "Only a submitted order can be decided on.");
        boolean approved = outcome.status() == ApprovalStatus.APPROVED;
        AuthenticatedUser by = outcome.decidedBy();
        if (by != null) {
            List<PurchaseOrderLine> current = lines.findByPurchaseOrderIdOrderByLineNumber(order.getId());
            approvals.require(by, new ApprovalSubject(ApprovalSubject.Kind.PURCHASE_ORDER, order.getId(),
                    order.getOrganizationId(), order.getNumber(), order.getCreatedBy(), order.getSubmittedBy(),
                    total(order, current), order.getCurrency(), order.getSupplierId()),
                    approved ? Decision.APPROVE : Decision.REJECT);
            if (approved) {
                orderRules.checkApprove(by, facts(order, current));
            }
        }
        String note = Texts.optional(outcome.comment());
        order.decide(approved, by == null ? null : by.id(), clock.instant(), note);
        audit.record(by == null ? new FlowActor(order.getOrganizationId()) : by,
                approved ? "procurement.order.approved" : "procurement.order.rejected", target(order),
                order.getNumber() + " through the flow" + (note == null ? "" : ": " + note));
        orders.saveAndFlush(order);
    }

    /** What flows and business rules may look at. */
    private Map<String, Object> facts(PurchaseOrder order, List<PurchaseOrderLine> current) {
        Map<String, Object> facts = new LinkedHashMap<>();
        facts.put("total", total(order, current));
        facts.put("currency", order.getCurrency());
        facts.put("lines", current.size());
        facts.put("expectedOn", order.getExpectedOn());
        facts.put("fromRequisition", order.getRequisitionId() != null);
        return facts;
    }

    /** The flow itself, when no person decided. */
    private record FlowActor(UUID organizationId) implements AuthenticatedUser {

        @Override
        public UUID id() {
            return null;
        }

        @Override
        public String username() {
            return "workflow";
        }
    }

    /** Only through the approval policies (decision 36). */
    @PreAuthorize("hasAuthority('" + ProcurementModule.APPROVE + "')")
    @Transactional
    public PurchaseOrderResponse approve(AuthenticatedUser caller, UUID id, DecisionRequest request) {
        return decide(caller, id, Decision.APPROVE, Texts.optional(request == null ? null : request.note()));
    }

    /** Needs a reason. The author can then reopen the order as a draft. */
    @PreAuthorize("hasAuthority('" + ProcurementModule.APPROVE + "')")
    @Transactional
    public PurchaseOrderResponse reject(AuthenticatedUser caller, UUID id, DecisionRequest request) {
        String note = Texts.optional(request == null ? null : request.note());
        if (note == null) {
            throw refused("Say why the order is rejected.");
        }
        return decide(caller, id, Decision.REJECT, note);
    }

    /** A submitted order is withdrawn, or a rejected one is made a draft again. */
    @PreAuthorize("hasAuthority('" + ProcurementModule.MANAGE + "')")
    @Transactional
    public PurchaseOrderResponse reopen(AuthenticatedUser caller, UUID id) {
        PurchaseOrder order = lock(caller, id);
        requireStatus(order, REOPENABLE, "Only a submitted or rejected order can go back to draft.");
        if (order.getStatus() == PurchaseOrderStatus.SUBMITTED) {
            flow.withdraw(caller, order.getId(), "The order went back to draft.");
        }
        order.reopen();
        audit.record(caller, "procurement.order.reopened", target(order), order.getNumber());
        return response(caller, orders.saveAndFlush(order));
    }

    /** The approved order was sent to the supplier; goods may now be received. */
    @PreAuthorize("hasAuthority('" + ProcurementModule.MANAGE + "')")
    @Transactional
    public PurchaseOrderResponse order(AuthenticatedUser caller, UUID id) {
        PurchaseOrder order = lock(caller, id);
        requireStatus(order, EnumSet.of(PurchaseOrderStatus.APPROVED), "Only an approved order can be sent.");
        references.requireActiveSupplier(caller.organizationId(), order.getSupplierId());
        references.requireActiveWarehouse(caller.organizationId(), order.getWarehouseId());
        order.order(caller.id(), clock.instant());
        audit.record(caller, "procurement.order.ordered", target(order), order.getNumber());
        return response(caller, orders.saveAndFlush(order));
    }

    /** Nothing more is expected from the supplier. */
    @PreAuthorize("hasAuthority('" + ProcurementModule.MANAGE + "')")
    @Transactional
    public PurchaseOrderResponse close(AuthenticatedUser caller, UUID id) {
        PurchaseOrder order = lock(caller, id);
        requireStatus(order, CLOSABLE, "Only an order sent to the supplier can be closed.");
        order.close(caller.id(), clock.instant());
        audit.record(caller, "procurement.order.closed", target(order), order.getNumber());
        return response(caller, orders.saveAndFlush(order));
    }

    /** Not once goods were received; close the order instead. */
    @PreAuthorize("hasAuthority('" + ProcurementModule.MANAGE + "')")
    @Transactional
    public PurchaseOrderResponse cancel(AuthenticatedUser caller, UUID id) {
        PurchaseOrder order = lock(caller, id);
        requireStatus(order, CANCELLABLE, "This order can no longer be cancelled.");
        boolean received = lines.findByPurchaseOrderIdOrderByLineNumber(order.getId()).stream()
                .anyMatch(line -> line.getReceivedQuantity().signum() > 0);
        if (received) {
            throw conflict("Goods were received for this order; close it instead.");
        }
        if (order.getStatus() == PurchaseOrderStatus.SUBMITTED) {
            flow.withdraw(caller, order.getId(), "The order was cancelled.");
        }
        order.cancel();
        audit.record(caller, "procurement.order.cancelled", target(order), order.getNumber());
        return response(caller, orders.saveAndFlush(order));
    }

    private PurchaseOrderResponse decide(AuthenticatedUser caller, UUID id, Decision decision, String note) {
        PurchaseOrder order = lock(caller, id);
        requireStatus(order, EnumSet.of(PurchaseOrderStatus.SUBMITTED), "Only a submitted order can be decided on.");
        if (flow.running(order.getOrganizationId(), order.getId()).isPresent()) {
            throw conflict("This order is being approved through a flow. Decide its task under My tasks.");
        }
        List<PurchaseOrderLine> current = lines.findByPurchaseOrderIdOrderByLineNumber(order.getId());
        approvals.require(caller, new ApprovalSubject(ApprovalSubject.Kind.PURCHASE_ORDER, order.getId(),
                order.getOrganizationId(), order.getNumber(), order.getCreatedBy(), order.getSubmittedBy(),
                total(order, current), order.getCurrency(), order.getSupplierId()), decision);
        boolean approved = decision == Decision.APPROVE;
        if (approved) {
            orderRules.checkApprove(caller, facts(order, current));
        }
        order.decide(approved, caller.id(), clock.instant(), note);
        audit.record(caller, approved ? "procurement.order.approved" : "procurement.order.rejected", target(order),
                order.getNumber() + (note == null ? "" : ": " + note));
        return response(caller, orders.saveAndFlush(order));
    }

    private PurchaseOrder fill(AuthenticatedUser caller, PurchaseOrder order, PurchaseOrderRequest request) {
        UUID organizationId = caller.organizationId();
        references.requireActiveSupplier(organizationId, request.supplierId());
        references.requireActiveWarehouse(organizationId, request.warehouseId());
        references.requireUsableLines(organizationId, request.lines().stream()
                .map(line -> new References.Line(line.productId(), line.unitId(), line.quantity())).toList());
        String currency = references.currency(organizationId, request.currency());
        order.describe(request.supplierId(), request.warehouseId(), currency, request.expectedOn(),
                Texts.optional(request.supplierReference()), Texts.optional(request.note()));
        order = orders.saveAndFlush(order);
        lines.deleteByPurchaseOrderId(order.getId());
        List<PurchaseOrderLine> replaced = new ArrayList<>();
        int number = 1;
        for (OrderLineRequest line : request.lines()) {
            replaced.add(new PurchaseOrderLine(organizationId, order.getId(), number++, line.productId(),
                    line.unitId(), line.quantity(), line.unitPrice(), Texts.optional(line.note())));
        }
        lines.saveAll(replaced);
        return order;
    }

    private void requireUsable(AuthenticatedUser caller, PurchaseOrder order, List<PurchaseOrderLine> current) {
        references.requireActiveSupplier(caller.organizationId(), order.getSupplierId());
        references.requireActiveWarehouse(caller.organizationId(), order.getWarehouseId());
        references.requireUsableLines(caller.organizationId(), current.stream()
                .map(line -> new References.Line(line.getProductId(), line.getUnitId(), line.getQuantity())).toList());
    }

    private PurchaseOrder lock(AuthenticatedUser caller, UUID id) {
        return orders.lockByIdAndOrganizationId(id, caller.organizationId()).orElseThrow(PurchaseOrderService::notFound);
    }

    private static void requireStatus(PurchaseOrder order, Set<PurchaseOrderStatus> allowed, String message) {
        if (!allowed.contains(order.getStatus())) {
            throw conflict(message + " " + order.getNumber() + " is " + describe(order.getStatus()) + ".");
        }
    }

    static String describe(Enum<?> status) {
        return status.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
    }

    private static BigDecimal total(PurchaseOrder order, List<PurchaseOrderLine> current) {
        return current.stream().filter(line -> line.getUnitPrice() != null)
                .map(line -> References.amount(line.getQuantity(), line.getUnitPrice(), order.getCurrency()))
                .reduce(References.amount(BigDecimal.ZERO, BigDecimal.ZERO, order.getCurrency()), BigDecimal::add);
    }

    /** Without a permission check, for callers that made their own. */
    PurchaseOrderResponse response(AuthenticatedUser caller, PurchaseOrder order) {
        UUID organizationId = caller.organizationId();
        List<PurchaseOrderLine> current = lines.findByPurchaseOrderIdOrderByLineNumber(order.getId());
        Map<UUID, ProductSummary> known = references.products(organizationId,
                current.stream().map(PurchaseOrderLine::getProductId).toList());
        List<OrderLineResponse> described = current.stream().map(line -> new OrderLineResponse(
                line.getLineNumber(), References.product(known, line.getProductId()),
                References.unit(known, line.getProductId(), line.getUnitId()), line.getQuantity(),
                line.getUnitPrice(), line.getUnitPrice() == null ? null
                        : References.amount(line.getQuantity(), line.getUnitPrice(), order.getCurrency()),
                line.getReceivedQuantity(), line.getNote())).toList();
        RequisitionReference requisition = order.getRequisitionId() == null ? null
                : requisitions.findByIdAndOrganizationId(order.getRequisitionId(), organizationId)
                        .map(found -> new RequisitionReference(found.getId(), found.getNumber(), found.getStatus()))
                        .orElse(null);
        return new PurchaseOrderResponse(order.getId(), order.getNumber(), order.getStatus(),
                references.supplier(organizationId, order.getSupplierId()),
                references.warehouse(organizationId, order.getWarehouseId()), order.getCurrency(),
                total(order, current), order.getExpectedOn(), order.getSupplierReference(), order.getNote(),
                requisition, described, order.getCreatedAt(), order.getUpdatedAt(), order.getCreatedBy(),
                order.getSubmittedAt(), order.getSubmittedBy(), order.getDecidedAt(), order.getDecidedBy(),
                order.getDecisionNote(), order.getOrderedAt(), order.getOrderedBy(), order.getClosedAt(),
                order.getClosedBy(), flow.latest(organizationId, order.getId()).map(ApprovalInstance::id).orElse(null));
    }

    private static String target(PurchaseOrder order) {
        return "purchase-order:" + order.getId();
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no such purchase order.");
    }
}
