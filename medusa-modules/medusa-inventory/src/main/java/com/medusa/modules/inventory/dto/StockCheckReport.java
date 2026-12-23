package com.medusa.modules.inventory.dto;

import java.time.Instant;
import java.util.List;

/**
 * Compares the stock totals with the movement ledger. Making it changes nothing.
 *
 * @param checkedStocks how many combinations of product, warehouse and location were compared
 * @param totalDiscrepancies all that were found; {@code discrepancies} lists the first of them
 * @param reservationDiscrepancies stock totals whose reserved quantity differs from the sum of their
 *     reservations (decision 38); should always be zero
 * @param holdDiscrepancies stock totals whose inspection or blocked quantity differs from the sum of
 *     their holds (decision 44); should always be zero
 * @param correlationId finds this check in the server log
 */
public record StockCheckReport(
        Instant checkedAt,
        long checkedStocks,
        long totalDiscrepancies,
        long reservationDiscrepancies,
        long holdDiscrepancies,
        String correlationId,
        List<StockDiscrepancy> discrepancies) {
}
