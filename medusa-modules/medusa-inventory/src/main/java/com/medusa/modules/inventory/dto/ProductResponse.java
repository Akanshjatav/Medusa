package com.medusa.modules.inventory.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * @param category null when there is none
 * @param defaultWarehouse null when there is none; {@code active} false once it was deactivated
 * @param units the other units, in the order they were given
 * @param customAttributes values of the published custom fields, in their order; fields without a
 *     value are left out
 */
public record ProductResponse(
        UUID id,
        String code,
        String name,
        String description,
        boolean active,
        CategoryReference category,
        UnitReference baseUnit,
        WarehouseReference defaultWarehouse,
        List<ProductUnitResponse> units,
        Map<String, Object> customAttributes,
        Instant createdAt,
        Instant updatedAt,
        UUID createdBy) {
}
