package com.medusa.modules.inventory.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.util.UUID;

/** @param factor base units in one of this unit, for example 12 for a box of 12 pieces */
public record ProductUnitRequest(
        @NotNull UUID unitId, @NotNull @Positive @Digits(integer = 15, fraction = 4) BigDecimal factor) {
}
