package com.medusa.modules.inventory.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * On-hand stock of a product in a warehouse, in the product's base unit.
 *
 * @param locationId always null until storage locations exist
 * @param inspection and {@code blocked}: held stock (decision 44)
 * @param available on hand minus reserved and held
 */
public record StockLevel(
        ProductReference product,
        WarehouseReference warehouse,
        UUID locationId,
        BigDecimal onHand,
        BigDecimal reserved,
        BigDecimal inspection,
        BigDecimal blocked,
        BigDecimal available,
        UnitReference unit,
        Instant updatedAt) {
}
