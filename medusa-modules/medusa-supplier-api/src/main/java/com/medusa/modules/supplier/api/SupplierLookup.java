package com.medusa.modules.supplier.api;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Lets other modules check the suppliers they refer to. A supplier of another organization is
 * treated exactly like one that does not exist. The caller checks its own permissions first.
 */
public interface SupplierLookup {

    /** Empty when there is no such supplier in the organization. Inactive suppliers are found. */
    Optional<SupplierSummary> find(UUID organizationId, UUID supplierId);

    /**
     * For a command that is about to use the supplier.
     *
     * @throws SupplierNotUsableException when the supplier is missing, of another organization or inactive
     */
    SupplierSummary requireActive(UUID organizationId, UUID supplierId);

    /** What the supplier says about a product it sells; empty when it does not sell it. */
    Optional<SuppliedProduct> supplied(UUID organizationId, UUID supplierId, UUID productId);

    /** The suppliers that sell a product, active ones only, by code. */
    List<SuppliedProduct> suppliersOf(UUID organizationId, UUID productId);
}
