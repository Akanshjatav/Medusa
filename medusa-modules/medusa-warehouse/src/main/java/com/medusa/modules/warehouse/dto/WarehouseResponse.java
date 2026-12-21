package com.medusa.modules.warehouse.dto;

import com.medusa.modules.warehouse.entity.Warehouse;
import java.time.Instant;
import java.util.UUID;

/**
 * @param description null when there is none
 * @param createdBy ID of the user who created the warehouse
 */
public record WarehouseResponse(
        UUID id,
        String code,
        String name,
        String description,
        boolean active,
        Instant createdAt,
        Instant updatedAt,
        UUID createdBy) {

    public static WarehouseResponse from(Warehouse source) {
        return new WarehouseResponse(
                source.getId(),
                source.getCode(),
                source.getName(),
                source.getDescription(),
                source.isActive(),
                source.getCreatedAt(),
                source.getUpdatedAt(),
                source.getCreatedBy());
    }
}
