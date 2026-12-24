package com.medusa.modules.reports.dto;

import java.util.List;

/** @param totals value of all rows per currency, never converted */
public record SpendReport(List<SpendRow> rows, int totalRows, List<Money> totals) {
}
