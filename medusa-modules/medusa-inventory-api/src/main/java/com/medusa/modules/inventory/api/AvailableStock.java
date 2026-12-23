package com.medusa.modules.inventory.api;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Stock of one product in one warehouse, in the product's base unit.
 *
 * @param inspection on hand but waiting for inspection (decision 44)
 * @param blocked on hand but blocked, for example by a recall
 * @param available on hand minus reserved, inspection and blocked; what can still be reserved or issued
 */
public record AvailableStock(UUID productId, UUID warehouseId, BigDecimal onHand, BigDecimal reserved,
        BigDecimal inspection, BigDecimal blocked, BigDecimal available) {
}
