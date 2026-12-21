package com.medusa.modules.inventory.dto;

import java.time.Instant;
import java.util.List;

/**
 * Compares the stock totals with the movement ledger. Making it changes nothing.
 *
 * @param checkedStocks how many combinations of product, warehouse and location were compared
 * @param totalDiscrepancies all that were found; {@code discrepancies} lists the first of them
 * @param correlationId finds this check in the server log
 */
public record StockCheckReport(
        Instant checkedAt,
        long checkedStocks,
        long totalDiscrepancies,
        String correlationId,
        List<StockDiscrepancy> discrepancies) {
}
