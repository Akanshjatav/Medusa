package com.medusa.modules.inventory.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;

/**
 * @param lineNumber a line of the document that is reversed
 * @param quantity how much of it, in the product's base unit
 */
public record ReverseStockLineRequest(@NotNull Integer lineNumber, @NotNull @Positive BigDecimal quantity) {
}
