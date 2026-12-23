package com.medusa.modules.sales.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

/**
 * @param orderLine the order line's number
 * @param quantity in the product's base unit; no more than was dispatched and not yet returned
 */
public record ReturnLineRequest(
        @NotNull @Min(1) Integer orderLine,
        @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 15, fraction = 4) BigDecimal quantity) {
}
