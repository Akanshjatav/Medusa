package com.medusa.modules.sales.api;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Tells other modules which customers received a product, such as for a recall (decision 47). The
 * caller checks its own permissions first.
 */
public interface DispatchHistory {

    /**
     * Posted dispatches of the product in the organization whose posting date is from {@code from} to
     * {@code to}, both included, oldest first. At most {@code limit}.
     */
    List<DispatchedGoods> dispatched(UUID organizationId, UUID productId, LocalDate from, LocalDate to, int limit);
}
