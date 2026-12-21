package com.medusa.modules.inventory.dto;

import com.medusa.modules.inventory.domain.StockDirection;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * @param unitId the product's base unit or one of its other units
 * @param direction {@code IN} adds stock, {@code OUT} removes it
 */
public record AdjustmentLineRequest(
        @NotNull UUID productId,
        @NotNull UUID unitId,
        @NotNull @Positive @Digits(integer = 15, fraction = 4) BigDecimal quantity,
        @NotNull StockDirection direction) {
}
