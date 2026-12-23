package com.medusa.modules.inventory.api;

import java.util.List;
import java.util.UUID;

/**
 * Held stock leaving one warehouse for good, such as goods that failed inspection.
 *
 * @param key identifies the business operation, so it is posted only once; the same rules as
 *     {@link StockReceipt#key()}, such as {@code quality.scrap:<id>}
 * @param reference shown with the stock document, such as the inspection number; optional
 * @param note optional
 * @param lines one to 200, each holder once
 */
public record StockScrap(String key, UUID warehouseId, String reference, String note, List<HeldIssueLine> lines) {

    public StockScrap {
        lines = List.copyOf(lines);
    }
}
