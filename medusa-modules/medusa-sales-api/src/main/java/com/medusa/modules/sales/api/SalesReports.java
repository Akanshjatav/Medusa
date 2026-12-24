package com.medusa.modules.sales.api;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Reads sales quantities for reports (decision 60). The caller checks its own permissions first.
 * Sales orders carry no prices, so this is quantities only, in each product's base unit.
 */
public interface SalesReports {

    /**
     * Per customer and product, for the period from {@code from} to {@code to}, both included, in the
     * organization's time zone: quantities on orders confirmed then (cancelled ones left out), and on
     * dispatches and returns posted then. A null customer or product means all. By customer code and
     * product. At most {@code limit} rows.
     */
    List<SalesQuantity> quantities(UUID organizationId, LocalDate from, LocalDate to, UUID customerId,
            UUID productId, int limit);
}
