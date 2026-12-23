package com.medusa.modules.workflow.api;

import com.medusa.contracts.security.AuthenticatedUser;
import java.util.Optional;
import java.util.UUID;

/**
 * Approvals of records through the organization's published flows. Calls join the caller's
 * transaction, so a record and its approval are saved together or not at all.
 */
public interface WorkflowApprovals {

    /** Whether the organization has a published flow for this kind of record, so approvals go through it. */
    boolean hasPublishedFlow(UUID organizationId, String subjectType);

    /**
     * Starts approving the record on the published flow's current version. While an approval of the
     * record is running, or after it was approved, it is returned instead, so asking again is safe.
     * When no step of the flow applies to the record, the approval is returned approved at once and
     * no {@link ApprovalOutcomes} bean is called: the caller acts on the result itself.
     *
     * @throws IllegalStateException when there is no published flow for this kind of record
     * @throws IllegalArgumentException when the kind of record is unknown or its facts do not fit
     */
    ApprovalInstance start(AuthenticatedUser caller, ApprovalRequest request);

    /** The record's latest approval, if it ever had one. */
    Optional<ApprovalInstance> latest(UUID organizationId, String subjectType, UUID subjectId);

    /**
     * Withdraws the record's running approval, for instance because the record went back to draft.
     * Its open tasks close. Returns empty when nothing was running. No {@link ApprovalOutcomes} bean is called.
     */
    Optional<ApprovalInstance> cancel(AuthenticatedUser caller, String subjectType, UUID subjectId, String reason);
}
