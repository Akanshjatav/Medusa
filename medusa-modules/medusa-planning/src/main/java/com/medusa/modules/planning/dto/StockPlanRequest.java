package com.medusa.modules.planning.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;

/**
 * In the product's base unit; {@code minimum <= reorderPoint < maximum}.
 *
 * @param minimum below this, stock is short
 * @param reorderPoint at or below this, counting what is on its way, a reorder is suggested
 * @param maximum a suggestion fills up to this
 * @param leadTimeDays how long a delivery takes; sets when a requisition is needed by
 */
public record StockPlanRequest(
        @NotNull @PositiveOrZero @Digits(integer = 15, fraction = 4) BigDecimal minimum,
        @NotNull @PositiveOrZero @Digits(integer = 15, fraction = 4) BigDecimal reorderPoint,
        @NotNull @PositiveOrZero @Digits(integer = 15, fraction = 4) BigDecimal maximum,
        @NotNull @Min(0) @Max(365) Integer leadTimeDays) {
}
