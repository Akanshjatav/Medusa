package com.medusa.modules.procurement.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

/**
 * @param orderLine the purchase order's line number
 * @param quantity  in the order line's unit, with no more decimals than the unit allows
 */
public record GoodsReceiptLineRequest(
        @NotNull @Min(1) Integer orderLine,
        @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 15, fraction = 4) BigDecimal quantity) {
}
