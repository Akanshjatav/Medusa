package com.medusa.modules.inventory.api;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * How much of a product one holder wants reserved.
 *
 * @param holder names what the stock is reserved for, unique in the organization and always for
 *     the same product and warehouse; 8 to 100 letters, digits, dots, colons, dashes or underscores,
 *     starting with the calling module's name, such as {@code sales.order-line:<id>}
 * @param quantity in {@code unitId}, zero or more; the holder's whole reservation, not an addition
 */
public record ReservationLine(String holder, UUID productId, UUID unitId, BigDecimal quantity) {
}
