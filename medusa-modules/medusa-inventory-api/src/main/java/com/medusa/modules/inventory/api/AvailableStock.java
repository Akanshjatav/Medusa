package com.medusa.modules.inventory.api;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Stock of one product in one warehouse, in the product's base unit.
 *
 * @param available on hand minus reserved; what can still be reserved or issued
 */
public record AvailableStock(UUID productId, UUID warehouseId, BigDecimal onHand, BigDecimal reserved,
        BigDecimal available) {
}
