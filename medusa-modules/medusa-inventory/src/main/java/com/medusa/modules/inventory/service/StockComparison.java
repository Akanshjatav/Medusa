package com.medusa.modules.inventory.service;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Compares stock totals with the ledger, in SQL. It only reads. */
@Component
class StockComparison {

    /** Each stock that has a total, a movement or both. A missing side counts as zero. */
    private static final String COMPARED = """
            with ledger as (
                select product_id, warehouse_id, location_id, sum(quantity) as total,
                       max(posted_at) as last_movement_at
                from inventory_stock_movements where organization_id = :organization
                group by product_id, warehouse_id, location_id),
            balance as (
                select product_id, warehouse_id, location_id, on_hand, updated_at
                from inventory_stock_balances where organization_id = :organization),
            compared as (
                select coalesce(l.product_id, b.product_id) as product_id,
                       coalesce(l.warehouse_id, b.warehouse_id) as warehouse_id,
                       coalesce(l.location_id, b.location_id) as location_id,
                       coalesce(l.total, 0) as expected, coalesce(b.on_hand, 0) as recorded,
                       b.updated_at as recorded_at, l.last_movement_at
                from ledger l full join balance b
                  on b.product_id = l.product_id and b.warehouse_id = l.warehouse_id
                 and coalesce(b.location_id, :none) = coalesce(l.location_id, :none))
            """;

    /** Stands for "no location": a full join cannot use IS NOT DISTINCT FROM. */
    private static final UUID NONE = new UUID(0, 0);

    private final JdbcClient jdbc;

    StockComparison(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    Counts count(UUID organizationId) {
        return jdbc.sql(COMPARED + """
                select count(*) as stocks, count(*) filter (where expected <> recorded) as discrepancies
                from compared""")
                .param("organization", organizationId).param("none", NONE)
                .query(Counts.class).single();
    }

    /** The largest differences first. */
    List<Difference> differences(UUID organizationId, int limit) {
        return jdbc.sql(COMPARED + """
                select c.*, (select m.document_id from inventory_stock_movements m
                             where m.organization_id = :organization and m.product_id = c.product_id
                               and m.warehouse_id = c.warehouse_id
                               and m.location_id is not distinct from c.location_id
                             order by m.posted_at desc, m.id desc limit 1) as last_document_id
                from compared c where c.expected <> c.recorded
                order by abs(c.recorded - c.expected) desc, c.product_id, c.warehouse_id, c.location_id
                limit :limit""")
                .param("organization", organizationId).param("none", NONE).param("limit", limit)
                .query((row, number) -> new Difference(
                        row.getObject("product_id", UUID.class),
                        row.getObject("warehouse_id", UUID.class),
                        row.getObject("location_id", UUID.class),
                        row.getBigDecimal("expected"),
                        row.getBigDecimal("recorded"),
                        instant(row.getTimestamp("recorded_at")),
                        instant(row.getTimestamp("last_movement_at")),
                        row.getObject("last_document_id", UUID.class)))
                .list();
    }

    /** The sum of all committed movements of one stock. */
    BigDecimal ledgerTotal(UUID organizationId, UUID productId, UUID warehouseId, UUID locationId) {
        return jdbc.sql("""
                select coalesce(sum(quantity), 0) from inventory_stock_movements
                where organization_id = :organization and product_id = :product and warehouse_id = :warehouse
                  and location_id is not distinct from cast(:location as uuid)""")
                .param("organization", organizationId)
                .param("product", productId)
                .param("warehouse", warehouseId)
                .param("location", locationId)
                .query(BigDecimal.class).single();
    }

    private static Instant instant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }

    record Counts(long stocks, long discrepancies) {
    }

    record Difference(UUID productId, UUID warehouseId, UUID locationId, BigDecimal expected, BigDecimal recorded,
            Instant recordedAt, Instant lastMovementAt, UUID lastDocumentId) {
    }
}
