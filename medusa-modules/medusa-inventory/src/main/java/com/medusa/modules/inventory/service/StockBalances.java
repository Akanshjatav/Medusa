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
 * {@link StockCheckService} locks the one row it repairs in the same way, and
 * {@link StockReservationService} the rows whose reservations it changes (decision 38).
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
        return lockTotals(stock).onHand();
    }

    /** @return on-hand and reserved stock, locked until the transaction ends */
    Totals lockTotals(StockIdentity stock) {
        return jdbc.sql("select on_hand, reserved from inventory_stock_balances where " + StockIdentity.MATCHES
                        + " for update")
                .params(stock.params())
                .query(Totals.class).single();
    }

    /** Only for a row this transaction has locked. */
    void setReserved(StockIdentity stock, BigDecimal reserved, Instant now) {
        jdbc.sql("update inventory_stock_balances set reserved = :reserved, updated_at = :now where "
                        + StockIdentity.MATCHES)
                .params(stock.params())
                .param("reserved", reserved)
                .param("now", Timestamp.from(now))
                .update();
    }

    /** How many stock totals of the organization differ from the sum of their reservations. */
    long reservationMismatches(UUID organization) {
        return jdbc.sql("""
                select count(*) from inventory_stock_balances b
                where b.organization_id = :organization
                  and b.reserved <> coalesce((select sum(r.quantity) from inventory_stock_reservations r
                      where r.organization_id = b.organization_id and r.product_id = b.product_id
                        and r.warehouse_id = b.warehouse_id
                        and r.location_id is not distinct from b.location_id), 0)""")
                .param("organization", organization)
                .query(Long.class).single();
    }

    record Totals(BigDecimal onHand, BigDecimal reserved) {

        BigDecimal available() {
            return onHand.subtract(reserved);
        }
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
