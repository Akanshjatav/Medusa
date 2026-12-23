package com.medusa.modules.workflow.api;

import com.medusa.contracts.security.AuthenticatedUser;
import java.util.UUID;

/**
 * An approval that was decided.
 *
 * @param decidedBy the person whose decision finished it, and the owning module acts as this person;
 *     null when the approval was rejected because a step's due time passed, and the module acts on its own
 * @param comment the reason given with a rejection, or the last approver's comment
 */
public record ApprovalOutcome(UUID instanceId, UUID organizationId, String subjectType, UUID subjectId, int round,
        ApprovalStatus status, AuthenticatedUser decidedBy, String comment) {
}
