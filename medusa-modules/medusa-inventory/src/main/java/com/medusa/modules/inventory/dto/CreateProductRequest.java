package com.medusa.modules.inventory.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * @param code letters, digits, - _ . and /; stored upper case and never changed afterwards
 * @param categoryId null for no category
 * @param baseUnitId the unit stock is counted in; never changed afterwards
 * @param defaultWarehouseId null for none; otherwise an active warehouse of the organization
 * @param units other units, null or empty for none
 * @param customAttributes values of the published custom fields by key; null for none
 */
public record CreateProductRequest(
        @NotBlank @Pattern(regexp = "\\s*[A-Za-z0-9][A-Za-z0-9_./-]{0,39}\\s*") String code,
        @NotBlank @Size(max = 200) String name,
        @Size(max = 2000) String description,
        UUID categoryId,
        @NotNull UUID baseUnitId,
        UUID defaultWarehouseId,
        @Size(max = 20) List<@Valid @NotNull ProductUnitRequest> units,
        @Size(max = 100) Map<String, Object> customAttributes) {
}
