package com.medusa.modules.inventory.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * A stock total that is not the sum of its movements, in the product's base unit.
 *
 * @param expected the sum of the movements, which is the truth
 * @param recorded the stored total, zero when there is none
 * @param difference recorded minus expected
 * @param recordedAt when the total last changed, or null when there is none
 * @param lastMovementAt null when there is no movement, and so is {@code lastDocumentId}
 */
public record StockDiscrepancy(
        ProductReference product,
        WarehouseReference warehouse,
        UUID locationId,
        BigDecimal expected,
        BigDecimal recorded,
        BigDecimal difference,
        UnitReference unit,
        Instant recordedAt,
        Instant lastMovementAt,
        UUID lastDocumentId) {
}
