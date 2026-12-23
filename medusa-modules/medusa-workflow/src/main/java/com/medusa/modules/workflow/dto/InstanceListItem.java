package com.medusa.modules.workflow.dto;

import com.medusa.modules.workflow.api.ApprovalStatus;
import java.time.Instant;
import java.util.UUID;

public record InstanceListItem(UUID id, String subjectType, String subjectName, UUID subjectId, String reference,
        String definitionKey, String definitionName, int version, int round, ApprovalStatus status,
        String currentStep, String startedBy, Instant startedAt, Instant finishedAt) {
}
