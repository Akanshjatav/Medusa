package com.medusa.modules.reports.dto;

import java.util.List;

/** @param by CUSTOMER (a row per customer and product) or PRODUCT (a row per product) */
public record SalesReport(String by, List<SalesRow> rows, int totalRows) {
}
