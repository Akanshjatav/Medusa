package com.medusa.modules.sales.dto;

import java.math.BigDecimal;

/**
 * All quantities are in {@code baseUnit}. The order line's figures are as they are now.
 *
 * @param dispatched by all posted dispatches of the order line
 * @param returned by all posted returns of the order line
 */
public record ReturnLineResponse(
        int lineNumber,
        int orderLine,
        ProductReference product,
        UnitReference baseUnit,
        BigDecimal quantity,
        BigDecimal dispatched,
        BigDecimal returned) {
}
