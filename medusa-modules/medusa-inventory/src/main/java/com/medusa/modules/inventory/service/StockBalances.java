package com.medusa.modules.inventory.service;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * On-hand stock rows. {@link StockPostingService} creates the missing rows, then locks every row
 * it needs, both in one fixed order, and only then checks and changes them. So concurrent
 * postings wait for each other, cannot deadlock and cannot take the same stock twice.
 * {@link StockCheckService} locks the one row it repairs in the same way.
 */
@Component
class StockBalances {

    private final JdbcClient jdbc;

    StockBalances(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Creates the row with zero stock, unless there is one. */
    void ensure(StockIdentity stock, Instant now) {
        jdbc.sql("""
                insert into inventory_stock_balances
                    (id, organization_id, product_id, warehouse_id, location_id, on_hand, updated_at)
                values (:id, :organization, :product, :warehouse, cast(:location as uuid), 0, :now)
                on conflict on constraint uq_inventory_stock_balances_stock do nothing""")
                .params(stock.params())
                .param("id", UUID.randomUUID())
                .param("now", Timestamp.from(now))
                .update();
    }

    /** @return on-hand stock, locked until the transaction ends */
    BigDecimal lock(StockIdentity stock) {
        return jdbc.sql("select on_hand from inventory_stock_balances where " + StockIdentity.MATCHES + " for update")
                .params(stock.params())
                .query(BigDecimal.class).single();
    }

    /** Only for a row this transaction has locked. */
    void set(StockIdentity stock, BigDecimal onHand, Instant now) {
        jdbc.sql("update inventory_stock_balances set on_hand = :onHand, updated_at = :now where "
                        + StockIdentity.MATCHES)
                .params(stock.params())
                .param("onHand", onHand)
                .param("now", Timestamp.from(now))
                .update();
    }
}
