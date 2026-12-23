package com.medusa.modules.sales.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * A new sales order, or all of a draft's contents; the lines replace the old ones.
 *
 * @param deliveryAddressId one of the customer's addresses; the customer's default when left out
 * @param requestedOn when the customer wants the goods; optional
 * @param customerReference such as the customer's own order number; optional
 */
public record SalesOrderRequest(
        @NotNull UUID customerId,
        @NotNull UUID warehouseId,
        UUID deliveryAddressId,
        LocalDate requestedOn,
        @Size(max = 100) String customerReference,
        @Size(max = 2000) String note,
        @NotEmpty @Size(max = 200) List<@NotNull @Valid SalesOrderLineRequest> lines) {
}
