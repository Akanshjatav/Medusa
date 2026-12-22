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
import com.medusa.modules.procurement.domain.RequisitionStatus;
import com.medusa.modules.procurement.dto.DecisionRequest;
import com.medusa.modules.procurement.dto.OrderFromRequisitionRequest;
import com.medusa.modules.procurement.dto.OrderReference;
import com.medusa.modules.procurement.dto.PageResponse;
import com.medusa.modules.procurement.dto.PurchaseOrderResponse;
import com.medusa.modules.procurement.dto.RequisitionLineRequest;
import com.medusa.modules.procurement.dto.RequisitionLineResponse;
import com.medusa.modules.procurement.dto.RequisitionListItem;
import com.medusa.modules.procurement.dto.RequisitionRequest;
import com.medusa.modules.procurement.dto.RequisitionResponse;
import com.medusa.modules.procurement.entity.PurchaseOrder;
import com.medusa.modules.procurement.entity.Requisition;
import com.medusa.modules.procurement.entity.RequisitionLine;
import com.medusa.modules.procurement.repository.NumberSequences;
import com.medusa.modules.procurement.repository.PurchaseOrderRepository;
import com.medusa.modules.procurement.repository.RequisitionLineRepository;
import com.medusa.modules.procurement.repository.RequisitionRepository;
import java.time.Clock;
import java.util.ArrayList;
import java.util.EnumSet;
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
 * Purchase requisitions: draft, submitted, approved or rejected, then made into a purchase order or
 * cancelled. A requisition never changes stock.
 */
@Service
public class RequisitionService {

    static final String NUMBER_KIND = "PR";

    private static final Set<RequisitionStatus> REOPENABLE =
            EnumSet.of(RequisitionStatus.SUBMITTED, RequisitionStatus.REJECTED);
    private static final Set<RequisitionStatus> CANCELLABLE = EnumSet.of(RequisitionStatus.DRAFT,
            RequisitionStatus.SUBMITTED, RequisitionStatus.APPROVED, RequisitionStatus.REJECTED);

    private final RequisitionRepository requisitions;
    private final RequisitionLineRepository lines;
    private final PurchaseOrderRepository orders;
    private final PurchaseOrderService orderService;
    private final NumberSequences numbers;
    private final References references;
    private final Approvals approvals;
    private final AuditRecorder audit;
    private final Clock clock;

    RequisitionService(RequisitionRepository requisitions, RequisitionLineRepository lines,
            PurchaseOrderRepository orders, PurchaseOrderService orderService, NumberSequences numbers,
            References references, Approvals approvals, AuditRecorder audit, Clock clock) {
        this.requisitions = requisitions;
        this.lines = lines;
        this.orders = orders;
        this.orderService = orderService;
        this.numbers = numbers;
        this.references = references;
        this.approvals = approvals;
        this.audit = audit;
        this.clock = clock;
    }

    /** Searches the number. Each filter is left out when null. */
    @PreAuthorize("hasAuthority('" + ProcurementModule.READ + "')")
    @Transactional(readOnly = true)
    public PageResponse<RequisitionListItem> list(AuthenticatedUser caller, int page, int size, String search,
            RequisitionStatus status, UUID warehouseId, Sort sort) {
        UUID organizationId = caller.organizationId();
        Page<Requisition> found = requisitions.search(organizationId, status, warehouseId,
                Texts.containing(search), PageRequest.of(page, size, sort));
        return PageResponse.from(found, requisition -> new RequisitionListItem(requisition.getId(),
                requisition.getNumber(), requisition.getStatus(),
                references.warehouse(organizationId, requisition.getWarehouseId()), requisition.getNeededBy(),
                lines.findByRequisitionIdOrderByLineNumber(requisition.getId()).size(), requisition.getCreatedAt(),
                requisition.getCreatedBy()));
    }

    /** A requisition of another organization gives the same answer as one that does not exist. */
    @PreAuthorize("hasAuthority('" + ProcurementModule.READ + "')")
    @Transactional(readOnly = true)
    public RequisitionResponse get(AuthenticatedUser caller, UUID id) {
        return response(caller, requisitions.findByIdAndOrganizationId(id, caller.organizationId())
                .orElseThrow(RequisitionService::notFound));
    }

    @PreAuthorize("hasAuthority('" + ProcurementModule.REQUEST + "')")
    @Transactional
    public RequisitionResponse create(AuthenticatedUser caller, RequisitionRequest request) {
        Requisition requisition = new Requisition(caller.organizationId(),
                numbers.next(caller.organizationId(), NUMBER_KIND), caller.id());
        requisition = fill(caller, requisition, request);
        audit.record(caller, "procurement.requisition.created", target(requisition), requisition.getNumber());
        return response(caller, requisition);
    }

    /** Only a draft can be changed. */
    @PreAuthorize("hasAuthority('" + ProcurementModule.REQUEST + "')")
    @Transactional
    public RequisitionResponse update(AuthenticatedUser caller, UUID id, RequisitionRequest request) {
        Requisition requisition = lock(caller, id);
        requireStatus(requisition, EnumSet.of(RequisitionStatus.DRAFT), "Only a draft requisition can be changed.");
        requisition = fill(caller, requisition, request);
        audit.record(caller, "procurement.requisition.updated", target(requisition), requisition.getNumber());
        return response(caller, requisition);
    }

    @PreAuthorize("hasAuthority('" + ProcurementModule.REQUEST + "')")
    @Transactional
    public RequisitionResponse submit(AuthenticatedUser caller, UUID id) {
        Requisition requisition = lock(caller, id);
        requireStatus(requisition, EnumSet.of(RequisitionStatus.DRAFT), "Only a draft requisition can be submitted.");
        List<RequisitionLine> current = lines.findByRequisitionIdOrderByLineNumber(requisition.getId());
        if (current.isEmpty()) {
            throw refused("A requisition needs at least one line.");
        }
        references.requireActiveWarehouse(caller.organizationId(), requisition.getWarehouseId());
        references.requireUsableLines(caller.organizationId(), current.stream()
                .map(line -> new References.Line(line.getProductId(), line.getUnitId(), line.getQuantity())).toList());
        requisition.submit(caller.id(), clock.instant());
        audit.record(caller, "procurement.requisition.submitted", target(requisition), requisition.getNumber());
        return response(caller, requisitions.saveAndFlush(requisition));
    }

    /** Only through the approval policies (decision 36). */
    @PreAuthorize("hasAuthority('" + ProcurementModule.APPROVE + "')")
    @Transactional
    public RequisitionResponse approve(AuthenticatedUser caller, UUID id, DecisionRequest request) {
        return decide(caller, id, Decision.APPROVE, Texts.optional(request == null ? null : request.note()));
    }

    /** Needs a reason. */
    @PreAuthorize("hasAuthority('" + ProcurementModule.APPROVE + "')")
    @Transactional
    public RequisitionResponse reject(AuthenticatedUser caller, UUID id, DecisionRequest request) {
        String note = Texts.optional(request == null ? null : request.note());
        if (note == null) {
            throw refused("Say why the requisition is rejected.");
        }
        return decide(caller, id, Decision.REJECT, note);
    }

    /** A submitted requisition is withdrawn, or a rejected one is made a draft again. */
    @PreAuthorize("hasAuthority('" + ProcurementModule.REQUEST + "')")
    @Transactional
    public RequisitionResponse reopen(AuthenticatedUser caller, UUID id) {
        Requisition requisition = lock(caller, id);
        requireStatus(requisition, REOPENABLE, "Only a submitted or rejected requisition can go back to draft.");
        requisition.reopen();
        audit.record(caller, "procurement.requisition.reopened", target(requisition), requisition.getNumber());
        return response(caller, requisitions.saveAndFlush(requisition));
    }

    @PreAuthorize("hasAuthority('" + ProcurementModule.REQUEST + "')")
    @Transactional
    public RequisitionResponse cancel(AuthenticatedUser caller, UUID id) {
        Requisition requisition = lock(caller, id);
        requireStatus(requisition, CANCELLABLE, "This requisition can no longer be cancelled.");
        requisition.cancel();
        audit.record(caller, "procurement.requisition.cancelled", target(requisition), requisition.getNumber());
        return response(caller, requisitions.saveAndFlush(requisition));
    }

    /** Makes a draft purchase order of an approved requisition; the requisition is then final. */
    @PreAuthorize("hasAuthority('" + ProcurementModule.MANAGE + "')")
    @Transactional
    public PurchaseOrderResponse order(AuthenticatedUser caller, UUID id, OrderFromRequisitionRequest request) {
        Requisition requisition = lock(caller, id);
        requireStatus(requisition, EnumSet.of(RequisitionStatus.APPROVED),
                "Only an approved requisition can be ordered.");
        PurchaseOrder order = orderService.createFromRequisition(caller, requisition,
                lines.findByRequisitionIdOrderByLineNumber(requisition.getId()), request.supplierId(),
                request.currency());
        requisition.ordered(order.getId());
        requisitions.saveAndFlush(requisition);
        audit.record(caller, "procurement.requisition.ordered", target(requisition),
                requisition.getNumber() + " in " + order.getNumber());
        return orderService.response(caller, order);
    }

    private RequisitionResponse decide(AuthenticatedUser caller, UUID id, Decision decision, String note) {
        Requisition requisition = lock(caller, id);
        requireStatus(requisition, EnumSet.of(RequisitionStatus.SUBMITTED),
                "Only a submitted requisition can be decided on.");
        approvals.require(caller, new ApprovalSubject(ApprovalSubject.Kind.REQUISITION, requisition.getId(),
                requisition.getOrganizationId(), requisition.getNumber(), requisition.getCreatedBy(),
                requisition.getSubmittedBy(), null, null, null), decision);
        boolean approved = decision == Decision.APPROVE;
        requisition.decide(approved, caller.id(), clock.instant(), note);
        audit.record(caller, approved ? "procurement.requisition.approved" : "procurement.requisition.rejected",
                target(requisition), requisition.getNumber() + (note == null ? "" : ": " + note));
        return response(caller, requisitions.saveAndFlush(requisition));
    }

    private Requisition fill(AuthenticatedUser caller, Requisition requisition, RequisitionRequest request) {
        UUID organizationId = caller.organizationId();
        references.requireActiveWarehouse(organizationId, request.warehouseId());
        references.requireUsableLines(organizationId, request.lines().stream()
                .map(line -> new References.Line(line.productId(), line.unitId(), line.quantity())).toList());
        requisition.describe(request.warehouseId(), request.neededBy(), Texts.optional(request.note()));
        requisition = requisitions.saveAndFlush(requisition);
        lines.deleteByRequisitionId(requisition.getId());
        List<RequisitionLine> replaced = new ArrayList<>();
        int number = 1;
        for (RequisitionLineRequest line : request.lines()) {
            replaced.add(new RequisitionLine(organizationId, requisition.getId(), number++, line.productId(),
                    line.unitId(), line.quantity(), Texts.optional(line.note())));
        }
        lines.saveAll(replaced);
        return requisition;
    }

    private Requisition lock(AuthenticatedUser caller, UUID id) {
        return requisitions.lockByIdAndOrganizationId(id, caller.organizationId())
                .orElseThrow(RequisitionService::notFound);
    }

    private static void requireStatus(Requisition requisition, Set<RequisitionStatus> allowed, String message) {
        if (!allowed.contains(requisition.getStatus())) {
            throw conflict(message + " " + requisition.getNumber() + " is "
                    + PurchaseOrderService.describe(requisition.getStatus()) + ".");
        }
    }

    private RequisitionResponse response(AuthenticatedUser caller, Requisition requisition) {
        UUID organizationId = caller.organizationId();
        List<RequisitionLine> current = lines.findByRequisitionIdOrderByLineNumber(requisition.getId());
        Map<UUID, ProductSummary> known = references.products(organizationId,
                current.stream().map(RequisitionLine::getProductId).toList());
        List<RequisitionLineResponse> described = current.stream().map(line -> new RequisitionLineResponse(
                line.getLineNumber(), References.product(known, line.getProductId()),
                References.unit(known, line.getProductId(), line.getUnitId()), line.getQuantity(), line.getNote()))
                .toList();
        OrderReference order = requisition.getPurchaseOrderId() == null ? null
                : orders.findByIdAndOrganizationId(requisition.getPurchaseOrderId(), organizationId)
                        .map(found -> new OrderReference(found.getId(), found.getNumber(), found.getStatus()))
                        .orElse(null);
        return new RequisitionResponse(requisition.getId(), requisition.getNumber(), requisition.getStatus(),
                references.warehouse(organizationId, requisition.getWarehouseId()), requisition.getNeededBy(),
                requisition.getNote(), described, order, requisition.getCreatedAt(), requisition.getUpdatedAt(),
                requisition.getCreatedBy(), requisition.getSubmittedAt(), requisition.getSubmittedBy(),
                requisition.getDecidedAt(), requisition.getDecidedBy(), requisition.getDecisionNote());
    }

    private static String target(Requisition requisition) {
        return "requisition:" + requisition.getId();
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no such requisition.");
    }
}
