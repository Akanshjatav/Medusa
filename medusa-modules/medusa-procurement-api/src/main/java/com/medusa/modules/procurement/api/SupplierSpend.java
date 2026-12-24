package com.medusa.modules.procurement.api;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * What was received from one supplier in one currency.
 *
 * @param receipts posted goods receipts
 * @param value received quantities times prices, of the priced lines
 * @param unpricedLines received lines whose order line has no price, left out of {@code value}
 */
public record SupplierSpend(UUID supplierId, String currency, long receipts, BigDecimal value, long unpricedLines) {
}
