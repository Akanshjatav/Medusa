package com.medusa.modules.inventory.dto;

import com.medusa.modules.inventory.entity.UnitOfMeasure;
import java.time.Instant;
import java.util.UUID;

/** @param createdBy ID of the user who created the unit */
public record UnitResponse(
        UUID id, String code, String name, int decimalPlaces, Instant createdAt, Instant updatedAt, UUID createdBy) {

    public static UnitResponse from(UnitOfMeasure source) {
        return new UnitResponse(source.getId(), source.getCode(), source.getName(), source.getDecimalPlaces(),
                source.getCreatedAt(), source.getUpdatedAt(), source.getCreatedBy());
    }
}
