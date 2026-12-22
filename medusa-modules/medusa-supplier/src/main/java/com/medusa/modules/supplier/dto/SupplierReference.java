package com.medusa.modules.supplier.dto;

import java.util.UUID;

public record SupplierReference(UUID id, String code, String name, boolean active) {
}
