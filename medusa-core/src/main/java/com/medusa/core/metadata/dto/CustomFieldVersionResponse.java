package com.medusa.core.metadata.dto;

import com.medusa.contracts.metadata.CustomFieldDefinition;
import java.time.Instant;
import java.util.UUID;

/** @param status DRAFT, PUBLISHED or SUPERSEDED */
public record CustomFieldVersionResponse(
        int version,
        String status,
        CustomFieldDefinition definition,
        Instant createdAt,
        UUID createdBy,
        Instant publishedAt,
        UUID publishedBy) {
}
