package com.medusa.modules.procurement.dto;

import java.util.UUID;

/** Code and name are null when the supplier no longer exists. */
public record SupplierReference(UUID id, String code, String name, boolean active) {
}
