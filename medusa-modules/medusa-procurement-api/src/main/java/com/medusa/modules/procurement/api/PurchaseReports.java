package com.medusa.modules.procurement.api;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Reads posted goods receipts for reports (decision 60). The caller checks its own permissions
 * first. Values are quantity received times the order line's price, in the order's currency, never
 * converted. Posted receipts are final, so these sums never go back.
 */
public interface PurchaseReports {

    /**
     * Goods received per supplier and currency, for receipts whose posting date is from {@code from}
     * to {@code to}, both included, by supplier and currency. A null supplier means all. At most
     * {@code limit} rows.
     */
    List<SupplierSpend> spend(UUID organizationId, LocalDate from, LocalDate to, UUID supplierId, int limit);

    /**
     * Everything ever received of the products on priced order lines, per product, unit and
     * currency, for valuing stock at the average price paid. At most 500 product IDs.
     */
    List<ReceivedValue> received(UUID organizationId, Collection<UUID> productIds);
}
