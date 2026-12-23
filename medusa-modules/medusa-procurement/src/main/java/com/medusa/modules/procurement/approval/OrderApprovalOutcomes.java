package com.medusa.modules.procurement.approval;

import com.medusa.modules.procurement.service.PurchaseOrderService;
import com.medusa.modules.workflow.api.ApprovalOutcome;
import com.medusa.modules.workflow.api.ApprovalOutcomes;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/** Applies a decided order approval through the order's own command and its checks (decision 52). */
@Component
class OrderApprovalOutcomes implements ApprovalOutcomes {

    private final ObjectProvider<PurchaseOrderService> orders;

    OrderApprovalOutcomes(ObjectProvider<PurchaseOrderService> orders) {
        this.orders = orders;
    }

    @Override
    public String subjectType() {
        return OrderApprovalFlow.SUBJECT;
    }

    @Override
    public void approved(ApprovalOutcome outcome) {
        orders.getObject().decided(outcome);
    }

    @Override
    public void rejected(ApprovalOutcome outcome) {
        orders.getObject().decided(outcome);
    }
}
