package com.medusa.modules.reports.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * @param rows the first 500 rows
 * @param totalRows all rows, as in the CSV
 * @param totalIn quantity in over all rows; only when one product is chosen, since units differ
 * @param totalOut quantity out over all rows, as a positive number; only when one product is chosen
 */
public record MovementReport(List<MovementRow> rows, int totalRows, BigDecimal totalIn, BigDecimal totalOut) {
}
