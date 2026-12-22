package com.medusa.modules.supplier.dto;

import java.util.UUID;

/** A product as Inventory shows it; code and name are null if Inventory no longer knows it. */
public record ProductReference(UUID id, String code, String name, boolean active) {
}
