package com.medusa.modules.inventory.api;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * A holder's hold, in the product's base unit.
 *
 * @param requested what the request asked for; the same as {@code held} when only read
 * @param held what is held now; less than requested only for a partial request
 */
public record HeldStock(String holder, HoldState state, UUID productId, UUID warehouseId, BigDecimal requested,
        BigDecimal held) {
}
