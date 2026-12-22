package com.medusa.modules.supplier.dto;

import java.time.Instant;

/**
 * A product a supplier sells.
 *
 * @param purchaseUnit null for the product's base unit
 */
public record SupplierProductResponse(
        SupplierReference supplier,
        ProductReference product,
        String supplierProductCode,
        Integer leadTimeDays,
        UnitReference purchaseUnit,
        String note,
        Instant updatedAt) {
}
