package com.medusa.modules.inventory.dto;

import com.medusa.modules.inventory.entity.ProductCategory;
import java.time.Instant;
import java.util.UUID;

/**
 * @param description null when there is none
 * @param createdBy ID of the user who created the category
 */
public record CategoryResponse(
        UUID id, String code, String name, String description, Instant createdAt, Instant updatedAt, UUID createdBy) {

    public static CategoryResponse from(ProductCategory source) {
        return new CategoryResponse(source.getId(), source.getCode(), source.getName(), source.getDescription(),
                source.getCreatedAt(), source.getUpdatedAt(), source.getCreatedBy());
    }
}
