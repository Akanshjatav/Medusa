package com.medusa.modules.inventory.service;

import com.medusa.modules.inventory.api.StockMovementLine;
import com.medusa.modules.inventory.api.StockPosition;
import com.medusa.modules.inventory.api.StockReports;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Reads balances and movements for reports, through {@link StockReports} (decision 60). */
@Component
class InventoryStockReports implements StockReports {

    private final JdbcClient jdbc;

    InventoryStockReports(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public List<StockPosition> stock(UUID organizationId, UUID warehouseId, UUID productId, int limit) {
        return jdbc.sql("""
                select p.id as product_id, p.code as product_code, p.name as product_name, u.code as unit_code,
                       b.warehouse_id, sum(b.on_hand) as on_hand, sum(b.reserved) as reserved,
                       sum(b.inspection) as inspection, sum(b.blocked) as blocked
                from inventory_stock_balances b
                join inventory_products p on p.id = b.product_id
                join inventory_units u on u.id = p.base_unit_id
                where b.organization_id = :organization
                  and (cast(:warehouse as uuid) is null or b.warehouse_id = :warehouse)
                  and (cast(:product as uuid) is null or b.product_id = :product)
                group by p.id, u.code, b.warehouse_id
                having sum(b.on_hand) <> 0
                order by p.code, b.warehouse_id
                limit :limit""")
                .param("organization", organizationId)
                .param("warehouse", warehouseId)
                .param("product", productId)
                .param("limit", limit)
                .query(StockPosition.class)
                .list();
    }

    @Override
    @Transactional(readOnly = true)
    public List<StockMovementLine> movements(UUID organizationId, LocalDate from, LocalDate to, UUID warehouseId,
            UUID productId, int limit) {
        // The running balance is taken over all earlier movements of the product in the warehouse,
        // then the period is cut out of it. Order is by posting date, then by when it was posted.
        return jdbc.sql("""
                select * from (
                    select m.id as movement_id, m.posting_date, m.posted_at, d.id as document_id,
                           d.type as document_type, d.reverses_id is not null as reversal, d.made_by_module,
                           d.reference, p.id as product_id, p.code as product_code, p.name as product_name,
                           u.code as unit_code, m.warehouse_id, m.quantity,
                           sum(m.quantity) over (partition by m.product_id, m.warehouse_id
                                                 order by m.posting_date, m.posted_at, m.id) as balance_after
                    from inventory_stock_movements m
                    join inventory_stock_documents d on d.id = m.document_id
                    join inventory_products p on p.id = m.product_id
                    join inventory_units u on u.id = p.base_unit_id
                    where m.organization_id = :organization and m.posting_date <= :to
                      and (cast(:warehouse as uuid) is null or m.warehouse_id = :warehouse)
                      and (cast(:product as uuid) is null or m.product_id = :product)
                ) ledger
                where posting_date >= :from
                order by posting_date, posted_at, movement_id
                limit :limit""")
                .param("organization", organizationId)
                .param("from", from)
                .param("to", to)
                .param("warehouse", warehouseId)
                .param("product", productId)
                .param("limit", limit)
                .query(StockMovementLine.class)
                .list();
    }

    @Override
    public int countMovements(UUID organizationId, LocalDate from, LocalDate to, UUID warehouseId, UUID productId,
            int atMost) {
        return jdbc.sql("""
                select count(*) from (
                    select 1 from inventory_stock_movements m
                    where m.organization_id = :organization and m.posting_date between :from and :to
                      and (cast(:warehouse as uuid) is null or m.warehouse_id = :warehouse)
                      and (cast(:product as uuid) is null or m.product_id = :product)
                    limit :atMost
                ) counted""")
                .param("organization", organizationId)
                .param("from", from)
                .param("to", to)
                .param("warehouse", warehouseId)
                .param("product", productId)
                .param("atMost", atMost)
                .query(Integer.class)
                .single();
    }
}
