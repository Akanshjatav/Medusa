package com.medusa.modules.workflow.dto;

import com.medusa.modules.workflow.domain.VersionStatus;
import java.time.Instant;

public record VersionSummary(int number, VersionStatus status, int steps, Instant createdAt, Instant updatedAt,
        Instant publishedAt, Instant retiredAt) {
}
