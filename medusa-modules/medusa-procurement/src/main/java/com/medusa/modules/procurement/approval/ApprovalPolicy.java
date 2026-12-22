package com.medusa.modules.procurement.approval;

import com.medusa.contracts.security.AuthenticatedUser;

/**
 * The approval extension point (decision 36). Every bean of this type is asked, in
 * {@link org.springframework.core.annotation.Order} order, before a submitted requisition or
 * purchase order is approved or rejected; the first refusal wins. The default is
 * {@link SeparateApproverPolicy}. A later workflow engine or rules module adds its own policy, for
 * example a second approval above an amount.
 *
 * <p>Policies only decide whether the decision may be made now. They cannot skip the rules that
 * stay in the services whatever the policies say: the approver holds the approval permission, the
 * record belongs to their organization, and it is waiting for a decision.
 */
public interface ApprovalPolicy {

    ApprovalVerdict review(AuthenticatedUser approver, ApprovalSubject subject, Decision decision);

    enum Decision {
        APPROVE,
        REJECT
    }
}
