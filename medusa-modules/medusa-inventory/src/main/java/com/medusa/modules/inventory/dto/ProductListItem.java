package com.medusa.modules.inventory.dto;

import java.util.Map;
import java.util.UUID;

/**
 * A product in a list.
 *
 * @param category null when there is none
 * @param customAttributes values of the published custom fields, as in {@link ProductResponse}
 */
public record ProductListItem(
        UUID id, String code, String name, boolean active, CategoryReference category, UnitReference baseUnit,
        Map<String, Object> customAttributes) {
}
