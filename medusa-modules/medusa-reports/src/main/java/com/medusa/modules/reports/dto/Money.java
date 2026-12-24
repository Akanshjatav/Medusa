package com.medusa.modules.reports.dto;

import java.math.BigDecimal;

/**
 * A value in one currency.
 *
 * @param unitPrice for stock, the average price paid per base unit; otherwise null
 */
public record Money(String currency, BigDecimal unitPrice, BigDecimal value) {
}
