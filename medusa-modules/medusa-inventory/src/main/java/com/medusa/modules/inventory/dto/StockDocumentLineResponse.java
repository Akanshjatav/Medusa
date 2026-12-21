package com.medusa.modules.inventory.dto;

import com.medusa.modules.inventory.domain.StockDirection;
import java.math.BigDecimal;

/**
 * A line as entered, and the same amount in the product's base unit.
 *
 * @param reversedQuantity how much of {@code baseQuantity} reversals have undone
 */
public record StockDocumentLineResponse(
        int lineNumber,
        ProductReference product,
        StockDirection direction,
        BigDecimal quantity,
        UnitReference unit,
        BigDecimal baseQuantity,
        UnitReference baseUnit,
        BigDecimal reversedQuantity) {
}
