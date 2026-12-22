package com.medusa.modules.procurement.dto;

import java.math.BigDecimal;

/**
 * @param lineTotal quantity times unit price, rounded to the currency; null without a price
 * @param receivedQuantity in the line's unit, added up by goods receipts
 */
public record OrderLineResponse(
        int lineNumber,
        ProductReference product,
        UnitReference unit,
        BigDecimal quantity,
        BigDecimal unitPrice,
        BigDecimal lineTotal,
        BigDecimal receivedQuantity,
        String note) {
}
