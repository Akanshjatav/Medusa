package com.medusa.core.metadata.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * @param status DRAFT (never published), PUBLISHED or RETIRED (published once, not now)
 * @param published the version records show, or null
 * @param draft the version waiting to be published, or null
 * @param versions all versions, the newest first
 */
public record CustomFieldResponse(
        UUID id,
        String entity,
        String moduleId,
        String key,
        String status,
        CustomFieldVersionResponse published,
        CustomFieldVersionResponse draft,
        List<CustomFieldVersionResponse> versions,
        Instant createdAt) {
}
