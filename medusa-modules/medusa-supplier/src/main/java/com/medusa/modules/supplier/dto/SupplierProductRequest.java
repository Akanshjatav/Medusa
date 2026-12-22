package com.medusa.modules.supplier.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * Everything is optional.
 *
 * @param purchaseUnitId one of the product's units; leave out for its base unit
 */
public record SupplierProductRequest(
        @Size(max = 50) String supplierProductCode,
        @Min(0) @Max(365) Integer leadTimeDays,
        UUID purchaseUnitId,
        @Size(max = 500) String note) {
}
