package com.medusa.core.metadata.dto;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * @param mine whether the caller created it
 * @param editable whether the caller may change or delete it: their own view, or a shared one when
 *     they may share views
 */
public record SavedViewResponse(
        UUID id,
        String list,
        String name,
        boolean shared,
        boolean mine,
        boolean editable,
        String ownerName,
        Map<String, Object> settings,
        Instant createdAt,
        Instant updatedAt) {
}
