package com.medusa.modules.procurement.approval;

import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.workflow.api.ApprovalInstance;
import com.medusa.modules.workflow.api.ApprovalRequest;
import com.medusa.modules.workflow.api.ApprovalStatus;
import com.medusa.modules.workflow.api.FactDefinition;
import com.medusa.modules.workflow.api.FactType;
import com.medusa.modules.workflow.api.WorkflowApprovals;
import com.medusa.modules.workflow.api.WorkflowSubject;
import com.medusa.modules.workflow.api.WorkflowSubjects;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Purchase orders as records the workflow module can approve (decision 52). When the organization
 * has a published flow for them, a submitted order is approved through it; otherwise the approval
 * policies decide as before. The workflow module is optional: without it nothing here applies.
 */
@Component
public class OrderApprovalFlow implements WorkflowSubjects {

    public static final String SUBJECT = "procurement.purchase-order";

    private final ObjectProvider<WorkflowApprovals> workflow;

    OrderApprovalFlow(ObjectProvider<WorkflowApprovals> workflow) {
        this.workflow = workflow;
    }

    @Override
    public List<WorkflowSubject> workflowSubjects() {
        return List.of(new WorkflowSubject(SUBJECT, "medusa-procurement", "Purchase orders", List.of(
                new FactDefinition("total", "Order total", FactType.NUMBER),
                new FactDefinition("currency", "Currency", FactType.TEXT),
                new FactDefinition("lines", "Number of lines", FactType.NUMBER),
                new FactDefinition("expectedOn", "Expected on", FactType.DATE),
                new FactDefinition("fromRequisition", "Made from a requisition", FactType.BOOLEAN))));
    }

    /** Whether submitted orders go through a flow now. */
    public boolean applies(UUID organizationId) {
        WorkflowApprovals approvals = workflow.getIfAvailable();
        return approvals != null && approvals.hasPublishedFlow(organizationId, SUBJECT);
    }

    /** Starts approving a submitted order; returns it approved at once when no step applies. */
    public ApprovalInstance start(AuthenticatedUser submitter, UUID orderId, String number, Map<String, Object> facts) {
        return workflow.getObject().start(submitter, new ApprovalRequest(SUBJECT, orderId, number, facts));
    }

    /** The order's approval, while one is running. */
    public Optional<ApprovalInstance> running(UUID organizationId, UUID orderId) {
        return latest(organizationId, orderId).filter(instance -> instance.status() == ApprovalStatus.RUNNING);
    }

    /** The order's latest approval through a flow. */
    public Optional<ApprovalInstance> latest(UUID organizationId, UUID orderId) {
        WorkflowApprovals approvals = workflow.getIfAvailable();
        return approvals == null ? Optional.empty() : approvals.latest(organizationId, SUBJECT, orderId);
    }

    /** Withdraws the order's running approval, if there is one. */
    public void withdraw(AuthenticatedUser caller, UUID orderId, String reason) {
        WorkflowApprovals approvals = workflow.getIfAvailable();
        if (approvals != null) {
            approvals.cancel(caller, SUBJECT, orderId, reason);
        }
    }
}
