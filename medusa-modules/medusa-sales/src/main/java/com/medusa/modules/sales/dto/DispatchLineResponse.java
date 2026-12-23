package com.medusa.modules.sales.dto;

import java.math.BigDecimal;

/**
 * All quantities are in {@code baseUnit}. The order line's figures are as they are now.
 *
 * @param ordered the order line's quantity
 * @param dispatched by all posted dispatches of the order line
 * @param reserved still reserved for the order line
 */
public record DispatchLineResponse(
        int lineNumber,
        int orderLine,
        ProductReference product,
        UnitReference baseUnit,
        BigDecimal quantity,
        BigDecimal ordered,
        BigDecimal dispatched,
        BigDecimal reserved) {
}
