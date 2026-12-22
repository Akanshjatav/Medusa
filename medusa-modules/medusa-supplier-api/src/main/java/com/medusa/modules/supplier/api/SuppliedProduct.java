package com.medusa.modules.supplier.api;

import java.util.UUID;

/**
 * A product that a supplier sells.
 *
 * @param supplierProductCode the supplier's own code for it; null when unknown
 * @param leadTimeDays days from ordering to delivery; null when unknown
 * @param purchaseUnitId the unit it is usually bought in, one of the product's units; null for the base unit
 */
public record SuppliedProduct(SupplierSummary supplier, UUID productId, String supplierProductCode,
        Integer leadTimeDays, UUID purchaseUnitId) {
}
