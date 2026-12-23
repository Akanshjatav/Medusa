package com.medusa.modules.workflow.api;

import java.util.UUID;

/**
 * One approval of a record, on one published version of a flow.
 *
 * @param round 1 for the first approval of the record, 2 after it was rejected and asked again, and so on
 */
public record ApprovalInstance(UUID id, String subjectType, UUID subjectId, String definitionKey, int version,
        int round, ApprovalStatus status) {
}
