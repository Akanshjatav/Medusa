package com.medusa.modules.supplier.api;

import java.util.UUID;

/**
 * What other modules may know about a supplier.
 *
 * @param code permanent, unique within the organization, upper case
 */
public record SupplierSummary(UUID id, String code, String name, boolean active) {
}
