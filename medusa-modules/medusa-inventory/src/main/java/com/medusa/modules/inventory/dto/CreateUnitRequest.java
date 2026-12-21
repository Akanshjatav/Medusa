package com.medusa.modules.inventory.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * @param code letters, digits, - and _; stored upper case and never changed afterwards
 * @param decimalPlaces decimals a quantity in this unit may have, 0 for whole pieces; fixed
 */
public record CreateUnitRequest(
        @NotBlank @Pattern(regexp = "\\s*[A-Za-z0-9][A-Za-z0-9_-]{0,19}\\s*") String code,
        @NotBlank @Size(max = 100) String name,
        @NotNull @Min(0) @Max(4) Integer decimalPlaces) {
}
