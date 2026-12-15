package com.medusa.modules.sample.dto;

import com.medusa.modules.sample.entity.SampleRecord;
import java.time.Instant;
import java.util.UUID;

/**
 * @param description null when there is none
 * @param createdBy ID of the user who created the record
 */
public record RecordResponse(UUID id, String name, String description, Instant createdAt, UUID createdBy) {

    public static RecordResponse from(SampleRecord source) {
        return new RecordResponse(
                source.getId(),
                source.getName(),
                source.getDescription(),
                source.getCreatedAt(),
                source.getCreatedBy());
    }
}
