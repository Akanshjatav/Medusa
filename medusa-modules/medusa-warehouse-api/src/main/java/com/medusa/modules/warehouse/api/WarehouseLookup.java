package com.medusa.modules.warehouse.api;

import java.util.Optional;
import java.util.UUID;

/**
 * Lets other modules check the warehouses they refer to. A warehouse of another organization is
 * treated exactly like one that does not exist. The caller checks its own permissions first.
 */
public interface WarehouseLookup {

    /** Empty when there is no such warehouse in the organization. Inactive warehouses are found. */
    Optional<WarehouseSummary> find(UUID organizationId, UUID warehouseId);

    /**
     * For a command that is about to use the warehouse.
     *
     * @throws WarehouseNotUsableException when the warehouse is missing, of another organization
     *                                     or inactive
     */
    WarehouseSummary requireActive(UUID organizationId, UUID warehouseId);
}
