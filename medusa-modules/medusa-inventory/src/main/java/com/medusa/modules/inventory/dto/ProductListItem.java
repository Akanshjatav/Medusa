package com.medusa.modules.inventory.dto;

import java.util.UUID;

/** A product in a list. @param category null when there is none */
public record ProductListItem(
        UUID id, String code, String name, boolean active, CategoryReference category, UnitReference baseUnit) {
}
