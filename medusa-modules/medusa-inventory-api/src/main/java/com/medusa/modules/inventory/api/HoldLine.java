package com.medusa.modules.inventory.api;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * How much of a product one holder wants held.
 *
 * @param holder names what the stock is held for, unique in the organization and always for the same
 *     product and warehouse; the same rules as {@link ReservationLine#holder()}, such as
 *     {@code quality.inspection:<id>}
 * @param quantity in {@code unitId}, zero or more; the holder's whole hold, not an addition
 */
public record HoldLine(String holder, UUID productId, UUID unitId, BigDecimal quantity) {
}
