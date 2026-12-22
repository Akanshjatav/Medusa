package com.medusa.modules.procurement.approval;

import com.medusa.contracts.security.AuthenticatedUser;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Asks every {@link ApprovalPolicy}. Used by the services; not an extension point itself. */
@Component
public class Approvals {

    private final List<ApprovalPolicy> policies;

    Approvals(List<ApprovalPolicy> policies) {
        if (policies.isEmpty()) {
            throw new IllegalStateException("At least one approval policy is required");
        }
        this.policies = List.copyOf(policies);
    }

    /** @throws ResponseStatusException 409 with the first policy's reason when one refuses */
    public void require(AuthenticatedUser approver, ApprovalSubject subject, ApprovalPolicy.Decision decision) {
        for (ApprovalPolicy policy : policies) {
            ApprovalVerdict verdict = policy.review(approver, subject, decision);
            if (!verdict.allowed()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, verdict.reason());
            }
        }
    }
}
