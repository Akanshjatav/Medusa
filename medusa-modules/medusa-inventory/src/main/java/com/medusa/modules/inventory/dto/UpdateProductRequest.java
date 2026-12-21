package com.medusa.modules.inventory.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * Replaces everything that may change. Code and base unit cannot be changed, so they are not part
 * of this request.
 *
 * @param units the complete list of other units; null or empty removes them all
 */
public record UpdateProductRequest(
        @NotBlank @Size(max = 200) String name,
        @Size(max = 2000) String description,
        UUID categoryId,
        UUID defaultWarehouseId,
        @Size(max = 20) List<@Valid @NotNull ProductUnitRequest> units) {
}
