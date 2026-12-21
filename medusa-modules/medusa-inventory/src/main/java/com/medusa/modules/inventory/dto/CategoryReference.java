package com.medusa.modules.inventory.dto;

import com.medusa.modules.inventory.entity.ProductCategory;
import java.util.UUID;

/** A category as shown inside a product. */
public record CategoryReference(UUID id, String code, String name) {

    public static CategoryReference from(ProductCategory source) {
        return new CategoryReference(source.getId(), source.getCode(), source.getName());
    }
}
