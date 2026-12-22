package com.medusa.modules.procurement.dto;

import java.util.UUID;

/** Code and name are null when Inventory no longer knows the product. */
public record ProductReference(UUID id, String code, String name, boolean active) {
}
