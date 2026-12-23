package com.medusa.modules.workflow.dto;

import com.medusa.modules.workflow.domain.VersionStatus;
import com.medusa.modules.workflow.flow.FlowStep;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record VersionResponse(UUID definitionId, int number, VersionStatus status, int revision,
        List<FlowStep> steps, Instant createdAt, Instant updatedAt, Instant publishedAt, Instant retiredAt) {
}
