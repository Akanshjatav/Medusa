package com.medusa.modules.inventory.api;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Held stock to issue.
 *
 * @param holder whose hold the stock comes from; it shrinks by the quantity issued
 * @param quantity in {@code unitId}, above zero, at most what the holder holds
 */
public record HeldIssueLine(String holder, UUID unitId, BigDecimal quantity) {
}
