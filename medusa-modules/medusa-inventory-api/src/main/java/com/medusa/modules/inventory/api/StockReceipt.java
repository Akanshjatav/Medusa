package com.medusa.modules.inventory.api;

import java.util.List;
import java.util.UUID;

/**
 * Stock to receive into one warehouse.
 *
 * @param key identifies the business operation, so it is posted only once; 8 to 100 letters,
 *     digits, dots, colons, dashes or underscores, starting with the calling module's name, such as
 *     {@code procurement.goods-receipt:<id>}
 * @param reference shown with the stock document, such as the goods receipt number; optional
 * @param note optional
 * @param lines one to 200
 */
public record StockReceipt(String key, UUID warehouseId, String reference, String note, List<StockReceiptLine> lines) {

    public StockReceipt {
        lines = List.copyOf(lines);
    }
}
