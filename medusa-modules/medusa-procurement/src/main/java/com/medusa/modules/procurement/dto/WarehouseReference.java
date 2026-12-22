package com.medusa.modules.procurement.dto;

import java.util.UUID;

/** Code and name are null when the warehouse no longer exists. */
public record WarehouseReference(UUID id, String code, String name, boolean active) {
}
