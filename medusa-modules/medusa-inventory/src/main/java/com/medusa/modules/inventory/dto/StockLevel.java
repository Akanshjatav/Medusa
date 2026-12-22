package com.medusa.modules.inventory.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * On-hand stock of a product in a warehouse, in the product's base unit.
 *
 * @param locationId always null until storage locations exist
 */
public record StockLevel(
        ProductReference product,
        WarehouseReference warehouse,
        UUID locationId,
        BigDecimal onHand,
        BigDecimal reserved,
        BigDecimal available,
        UnitReference unit,
        Instant updatedAt) {
}
