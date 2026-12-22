package com.medusa.modules.inventory.api;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Lets other modules check the products they refer to. A product of another organization is
 * treated exactly like one that does not exist. The caller checks its own permissions first.
 */
public interface ProductLookup {

    /** Empty when there is no such product in the organization. Inactive products are found. */
    Optional<ProductSummary> find(UUID organizationId, UUID productId);

    /** The products of the organization among {@code productIds}, in no particular order. At most 500 IDs. */
    List<ProductSummary> findAll(UUID organizationId, Collection<UUID> productIds);
}
