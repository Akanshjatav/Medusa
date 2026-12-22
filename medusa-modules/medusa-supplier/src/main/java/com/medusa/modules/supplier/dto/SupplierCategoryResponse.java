package com.medusa.modules.supplier.dto;

import com.medusa.modules.supplier.entity.SupplierCategory;
import java.time.Instant;
import java.util.UUID;

public record SupplierCategoryResponse(
        UUID id, String code, String name, String description, Instant createdAt, Instant updatedAt) {

    public static SupplierCategoryResponse from(SupplierCategory source) {
        return new SupplierCategoryResponse(source.getId(), source.getCode(), source.getName(),
                source.getDescription(), source.getCreatedAt(), source.getUpdatedAt());
    }
}
