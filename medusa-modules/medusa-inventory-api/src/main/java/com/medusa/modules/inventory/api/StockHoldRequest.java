package com.medusa.modules.inventory.api;

import java.util.List;
import java.util.UUID;

/**
 * Holds in one warehouse, made together, all in the same state.
 *
 * @param partial when there is not enough free stock for a line: true holds what there is, false
 *     refuses the whole request
 * @param reference kept in the history of each hold, such as an inspection number; optional
 * @param note kept in the history, such as why stock is blocked; optional
 * @param lines one to 200, each holder once
 */
public record StockHoldRequest(UUID warehouseId, HoldState state, boolean partial, String reference, String note,
        List<HoldLine> lines) {

    public StockHoldRequest {
        lines = List.copyOf(lines);
    }
}
