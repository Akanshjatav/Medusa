package com.medusa.modules.inventory.domain;

import java.math.BigDecimal;

/**
 * How much of one line to reverse.
 *
 * @param lineNumber of the document that is reversed
 * @param quantity in the product's base unit
 */
public record ReverseStockLine(int lineNumber, BigDecimal quantity) {
}
