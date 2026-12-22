package com.medusa.modules.procurement.approval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThatNoException;

import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.procurement.approval.ApprovalPolicy.Decision;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class ApprovalsTest {

    private static final UUID AUTHOR = UUID.randomUUID();
    private static final UUID SUBMITTER = UUID.randomUUID();

    private static final ApprovalSubject ORDER = new ApprovalSubject(ApprovalSubject.Kind.PURCHASE_ORDER,
            UUID.randomUUID(), UUID.randomUUID(), "PO-00001", AUTHOR, SUBMITTER, new BigDecimal("1500.00"), "INR",
            UUID.randomUUID());

    @Test
    void theDefaultPolicyRefusesTheAuthorAndTheSubmitter() {
        Approvals approvals = new Approvals(List.of(new SeparateApproverPolicy()));

        assertThatThrownBy(() -> approvals.require(user(AUTHOR), ORDER, Decision.APPROVE))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Someone other than its author or submitter must approve or reject PO-00001.");
        assertThatThrownBy(() -> approvals.require(user(SUBMITTER), ORDER, Decision.REJECT))
                .isInstanceOf(ResponseStatusException.class);
        assertThatNoException().isThrownBy(() -> approvals.require(user(UUID.randomUUID()), ORDER, Decision.APPROVE));
    }

    @Test
    void everyPolicyMustAgreeAndTheFirstRefusalIsGiven() {
        ApprovalPolicy limit = (approver, subject, decision) ->
                decision == Decision.APPROVE && subject.total().compareTo(new BigDecimal("1000")) > 0
                        ? ApprovalVerdict.refuse("Orders above 1000 need a second approval.")
                        : ApprovalVerdict.allow();
        Approvals approvals = new Approvals(List.of(new SeparateApproverPolicy(), limit));

        assertThatThrownBy(() -> approvals.require(user(UUID.randomUUID()), ORDER, Decision.APPROVE))
                .hasMessageContaining("Orders above 1000 need a second approval.");
        assertThatNoException().isThrownBy(() -> approvals.require(user(UUID.randomUUID()), ORDER, Decision.REJECT));
        assertThatThrownBy(() -> approvals.require(user(AUTHOR), ORDER, Decision.APPROVE))
                .hasMessageContaining("Someone other than its author");
    }

    @Test
    void thereIsAlwaysAPolicy() {
        assertThatThrownBy(() -> new Approvals(List.of())).isInstanceOf(IllegalStateException.class);
        assertThat(ApprovalVerdict.allow().allowed()).isTrue();
    }

    private static AuthenticatedUser user(UUID id) {
        return new AuthenticatedUser() {
            @Override
            public UUID id() {
                return id;
            }

            @Override
            public String username() {
                return "someone";
            }

            @Override
            public UUID organizationId() {
                return ORDER.organizationId();
            }
        };
    }
}
