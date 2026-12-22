package com.medusa.modules.inventory.api;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * @param unitId one of the product's units, see {@link ProductSummary#units()}
 * @param quantity positive, in {@code unitId}
 */
public record StockReceiptLine(UUID productId, UUID unitId, BigDecimal quantity) {
}
