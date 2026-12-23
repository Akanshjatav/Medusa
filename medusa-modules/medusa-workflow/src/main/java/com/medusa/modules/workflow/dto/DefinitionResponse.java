package com.medusa.modules.workflow.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A flow with its versions, newest first. */
public record DefinitionResponse(UUID id, String key, String name, String description, String subjectType,
        String subjectName, boolean subjectAvailable, List<VersionSummary> versions, Instant createdAt,
        Instant updatedAt) {
}
