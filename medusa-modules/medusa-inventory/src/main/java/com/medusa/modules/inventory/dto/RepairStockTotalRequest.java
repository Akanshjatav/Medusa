package com.medusa.modules.inventory.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * Sets one stock total to the sum of its movements.
 *
 * @param locationId null for stock without a location
 * @param expected the sum of the movements, as the report showed it
 * @param recorded the stored total, as the report showed it
 * @param reason goes into the audit log, whose entries are short
 */
public record RepairStockTotalRequest(
        @NotNull UUID productId,
        @NotNull UUID warehouseId,
        UUID locationId,
        @NotNull BigDecimal expected,
        @NotNull BigDecimal recorded,
        @NotBlank @Size(max = 300) String reason) {
}
