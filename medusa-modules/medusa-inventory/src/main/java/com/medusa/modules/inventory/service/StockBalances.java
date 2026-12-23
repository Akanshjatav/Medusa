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

    /** @return on-hand, reserved and held stock, locked until the transaction ends */
    Totals lockTotals(StockIdentity stock) {
        return jdbc.sql("select on_hand, reserved, inspection, blocked from inventory_stock_balances where "
                        + StockIdentity.MATCHES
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

    /** Only for a row this transaction has locked. */
    void setHeld(StockIdentity stock, BigDecimal inspection, BigDecimal blocked, Instant now) {
        jdbc.sql("update inventory_stock_balances set inspection = :inspection, blocked = :blocked, updated_at = :now"
                        + " where " + StockIdentity.MATCHES)
                .params(stock.params())
                .param("inspection", inspection)
                .param("blocked", blocked)
                .param("now", Timestamp.from(now))
                .update();
    }

    /** How many stock totals of the organization differ from the sum of their holds (decision 44). */
    long holdMismatches(UUID organization) {
        return jdbc.sql("""
                select count(*) from inventory_stock_balances b
                cross join lateral (
                    select coalesce(sum(h.quantity) filter (where h.state = 'INSPECTION'), 0) as inspection,
                           coalesce(sum(h.quantity) filter (where h.state = 'BLOCKED'), 0) as blocked
                    from inventory_stock_holds h
                    where h.organization_id = b.organization_id and h.product_id = b.product_id
                      and h.warehouse_id = b.warehouse_id
                      and h.location_id is not distinct from b.location_id) held
                where b.organization_id = :organization
                  and (b.inspection <> held.inspection or b.blocked <> held.blocked)""")
                .param("organization", organization)
                .query(Long.class).single();
    }

    record Totals(BigDecimal onHand, BigDecimal reserved, BigDecimal inspection, BigDecimal blocked) {

        /** Reserved and held: parts of on-hand that only their holders can take. */
        BigDecimal taken() {
            return reserved.add(inspection).add(blocked);
        }

        BigDecimal available() {
            return onHand.subtract(taken());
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
