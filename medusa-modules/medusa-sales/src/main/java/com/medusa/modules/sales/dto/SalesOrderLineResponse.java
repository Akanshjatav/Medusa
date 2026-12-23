package com.medusa.modules.sales.dto;

import java.math.BigDecimal;

/**
 * @param quantity in {@code unit}
 * @param baseQuantity, reserved, dispatched and shortfall are in {@code baseUnit}; baseQuantity is
 *     null and the others zero until the order is confirmed
 * @param returned sent back by the customer, by posted returns
 * @param shortfall ordered but neither reserved nor dispatched: stock that was not available
 */
public record SalesOrderLineResponse(
        int lineNumber,
        ProductReference product,
        UnitReference unit,
        BigDecimal quantity,
        UnitReference baseUnit,
        BigDecimal baseQuantity,
        BigDecimal reserved,
        BigDecimal dispatched,
        BigDecimal returned,
        BigDecimal shortfall,
        String note) {
}
