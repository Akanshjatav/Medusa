package com.medusa.modules.procurement.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.UUID;

/** @param quantity in the line's unit, with no more decimals than the unit allows */
public record RequisitionLineRequest(
        @NotNull UUID productId,
        @NotNull UUID unitId,
        @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 15, fraction = 4) BigDecimal quantity,
        @Size(max = 500) String note) {
}
