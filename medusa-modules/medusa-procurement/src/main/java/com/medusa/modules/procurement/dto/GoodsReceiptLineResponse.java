package com.medusa.modules.procurement.dto;

import java.math.BigDecimal;

/**
 * @param orderLine the purchase order's line number
 * @param ordered the order line's quantity
 * @param received of the order line by all posted receipts, this one included once posted
 */
public record GoodsReceiptLineResponse(
        int lineNumber,
        int orderLine,
        ProductReference product,
        UnitReference unit,
        BigDecimal quantity,
        BigDecimal ordered,
        BigDecimal received) {
}
