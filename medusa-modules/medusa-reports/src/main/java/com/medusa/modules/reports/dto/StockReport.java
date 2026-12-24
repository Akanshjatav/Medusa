package com.medusa.modules.reports.dto;

import java.util.List;

/**
 * @param rows the first 500 rows
 * @param totalRows all rows, as in the CSV
 * @param valued false when Procurement is off, so there are no prices
 * @param totals value of all rows per currency
 * @param unpriced rows without a price
 */
public record StockReport(List<StockRow> rows, int totalRows, boolean valued, List<Money> totals, int unpriced) {
}
