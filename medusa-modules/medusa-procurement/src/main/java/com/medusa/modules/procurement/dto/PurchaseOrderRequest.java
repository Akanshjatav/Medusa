package com.medusa.modules.procurement.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * A new purchase order, or all of a draft's contents; the lines replace the old ones.
 *
 * @param currency an ISO 4217 code; the organization's default currency when left out
 */
public record PurchaseOrderRequest(
        @NotNull UUID supplierId,
        @NotNull UUID warehouseId,
        @Pattern(regexp = "[A-Za-z]{3}") String currency,
        LocalDate expectedOn,
        @Size(max = 100) String supplierReference,
        @Size(max = 2000) String note,
        @NotEmpty @Size(max = 200) List<@NotNull @Valid OrderLineRequest> lines) {
}
