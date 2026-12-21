package com.medusa.modules.inventory.service;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * What makes two quantities the same stock: only quantities with the same identity are added up,
 * locked and checked together. This is the one place that says so for posting, balances and
 * repairs. A further part, such as a batch, is added here, in the tables and constraints of the
 * V2 migration and in {@link StockComparison} (decision 31).
 *
 * @param locationId null until storage locations exist; sorts first
 */
record StockIdentity(UUID organizationId, UUID productId, UUID warehouseId, UUID locationId)
        implements Comparable<StockIdentity> {

    /** Matches the rows of one identity in the ledger or the balances, with {@link #params()}. */
    static final String MATCHES = """
            organization_id = :organization and product_id = :product and warehouse_id = :warehouse
              and location_id is not distinct from cast(:location as uuid)""";

    /** The order in which rows are locked, always the same so postings cannot deadlock. */
    private static final Comparator<StockIdentity> ORDER = Comparator.comparing(StockIdentity::organizationId)
            .thenComparing(StockIdentity::productId)
            .thenComparing(StockIdentity::warehouseId)
            .thenComparing(StockIdentity::locationId, Comparator.nullsFirst(Comparator.naturalOrder()));

    Map<String, Object> params() {
        Map<String, Object> params = new HashMap<>();
        params.put("organization", organizationId);
        params.put("product", productId);
        params.put("warehouse", warehouseId);
        params.put("location", locationId);
        return params;
    }

    @Override
    public int compareTo(StockIdentity other) {
        return ORDER.compare(this, other);
    }
}
