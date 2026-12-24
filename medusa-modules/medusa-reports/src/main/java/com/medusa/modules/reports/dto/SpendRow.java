package com.medusa.modules.reports.dto;

import java.math.BigDecimal;
import java.util.UUID;

/** What was received from one supplier in one currency in the period. */
public record SpendRow(UUID supplierId, String supplierCode, String supplierName, String currency, long receipts,
        BigDecimal value, long unpricedLines) {
}
