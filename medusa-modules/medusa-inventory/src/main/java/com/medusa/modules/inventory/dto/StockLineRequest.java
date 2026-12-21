package com.medusa.modules.inventory.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.util.UUID;

/** @param unitId the product's base unit or one of its other units */
public record StockLineRequest(
        @NotNull UUID productId,
        @NotNull UUID unitId,
        @NotNull @Positive @Digits(integer = 15, fraction = 4) BigDecimal quantity) {
}
