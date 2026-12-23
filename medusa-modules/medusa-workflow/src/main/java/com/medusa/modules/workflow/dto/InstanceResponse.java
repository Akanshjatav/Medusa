package com.medusa.modules.workflow.dto;

import com.medusa.modules.workflow.api.ApprovalStatus;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** An approval with its version's steps, each with its tasks, and its history in order. */
public record InstanceResponse(UUID id, String subjectType, String subjectName, UUID subjectId, String reference,
        Map<String, Object> facts, UUID definitionId, String definitionKey, String definitionName, int version,
        int round, ApprovalStatus status, String startedBy, Instant startedAt, Instant finishedAt,
        List<StepItem> steps, List<HistoryItem> history) {
}
