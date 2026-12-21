package com.medusa.modules.inventory.dto;

import com.medusa.modules.inventory.entity.Product;
import java.util.UUID;

/** A product as shown inside stock data. */
public record ProductReference(UUID id, String code, String name, boolean active) {

    public static ProductReference from(Product source) {
        return new ProductReference(source.getId(), source.getCode(), source.getName(), source.isActive());
    }
}
