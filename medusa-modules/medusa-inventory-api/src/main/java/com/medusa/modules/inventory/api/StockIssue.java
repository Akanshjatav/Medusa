package com.medusa.modules.inventory.api;

import java.util.List;
import java.util.UUID;

/**
 * Reserved stock leaving one warehouse, such as a dispatch to a customer.
 *
 * @param key identifies the business operation, so it is posted only once; the same rules as
 *     {@link StockReceipt#key()}, such as {@code sales.dispatch:<id>}
 * @param reference shown with the stock document, such as the dispatch number; optional
 * @param note optional
 * @param lines one to 200, each holder once
 */
public record StockIssue(String key, UUID warehouseId, String reference, String note, List<ReservedIssueLine> lines) {

    public StockIssue {
        lines = List.copyOf(lines);
    }
}
