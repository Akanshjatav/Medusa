package com.medusa.modules.inventory.api;

import java.math.BigDecimal;
import java.util.UUID;

/** Stock of one product in one warehouse, in the product's base unit, for a report. */
public record StockPosition(UUID productId, String productCode, String productName, String unitCode,
        UUID warehouseId, BigDecimal onHand, BigDecimal reserved, BigDecimal inspection, BigDecimal blocked) {
}
