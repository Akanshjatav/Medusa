package com.medusa.modules.workflow.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * @param publishedVersion null when no version is published
 * @param draftVersion null when there is no draft
 */
public record DefinitionListItem(UUID id, String key, String name, String subjectType, String subjectName,
        Integer publishedVersion, Integer draftVersion, Instant updatedAt) {
}
