package com.medusa.modules.inventory.domain;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * @param unitId the product's base unit or one of its other units
 * @param quantity positive, in {@code unitId}
 * @param direction needed only on an adjustment; receipts add and issues remove
 */
public record NewStockLine(UUID productId, UUID unitId, BigDecimal quantity, StockDirection direction) {
}
