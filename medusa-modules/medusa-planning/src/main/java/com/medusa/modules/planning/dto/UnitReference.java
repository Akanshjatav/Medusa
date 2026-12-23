package com.medusa.modules.planning.dto;

import java.util.UUID;

/** Code and name are null when the product is no longer counted in the unit. */
public record UnitReference(UUID id, String code, String name) {
}
