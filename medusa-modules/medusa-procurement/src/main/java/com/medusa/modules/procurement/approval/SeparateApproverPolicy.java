package com.medusa.modules.procurement.approval;

import com.medusa.contracts.security.AuthenticatedUser;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** The default policy: nobody decides on what they created or submitted themselves. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class SeparateApproverPolicy implements ApprovalPolicy {

    @Override
    public ApprovalVerdict review(AuthenticatedUser approver, ApprovalSubject subject, Decision decision) {
        if (approver.id().equals(subject.authorId()) || approver.id().equals(subject.submitterId())) {
            return ApprovalVerdict.refuse(
                    "Someone other than its author or submitter must approve or reject " + subject.number() + ".");
        }
        return ApprovalVerdict.allow();
    }
}
