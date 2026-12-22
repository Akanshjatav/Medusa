package com.medusa.modules.inventory.api;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Reserved stock to issue.
 *
 * @param holder whose reservation the stock comes from; it shrinks by the quantity issued
 * @param quantity in {@code unitId}, above zero, at most what the holder has reserved
 */
public record ReservedIssueLine(String holder, UUID unitId, BigDecimal quantity) {
}
