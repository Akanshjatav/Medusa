package com.medusa.modules.warehouse.api;

import java.util.UUID;

/**
 * What other modules may know about a warehouse.
 *
 * @param code permanent, unique within the organization, upper case
 */
public record WarehouseSummary(UUID id, String code, String name, boolean active) {
}
