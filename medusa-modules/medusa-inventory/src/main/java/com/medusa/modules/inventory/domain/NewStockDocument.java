package com.medusa.modules.inventory.domain;

import java.util.List;
import java.util.UUID;

/**
 * What a draft stock document is made from. Phase 4's commands build it from their requests.
 *
 * @param reference optional business reference, such as a delivery note number
 * @param lines one to {@link #MAX_LINES}
 */
public record NewStockDocument(
        StockDocumentType type, UUID warehouseId, String reference, String note, List<NewStockLine> lines) {

    public static final int MAX_LINES = 200;
}
