package com.medusa.modules.sales.service;

import com.medusa.modules.sales.api.DispatchHistory;
import com.medusa.modules.sales.api.DispatchedGoods;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Reads posted dispatches for other modules, through {@link DispatchHistory} (decision 47). */
@Component
class SalesDispatchHistory implements DispatchHistory {

    private final JdbcClient jdbc;

    SalesDispatchHistory(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public List<DispatchedGoods> dispatched(UUID organizationId, UUID productId, LocalDate from, LocalDate to,
            int limit) {
        return jdbc.sql("""
                select d.id as dispatch_id, d.number as dispatch_number, d.posting_date, d.warehouse_id,
                       o.id as sales_order_id, o.number as sales_order_number, c.id as customer_id,
                       c.code as customer_code, c.name as customer_name, sum(l.quantity) as quantity
                from sales_dispatches d
                join sales_dispatch_lines l on l.dispatch_id = d.id
                join sales_orders o on o.id = d.sales_order_id
                join sales_customers c on c.id = o.customer_id
                where d.organization_id = :organization and d.status = 'POSTED'
                  and l.product_id = :product and d.posting_date between :from and :to
                group by d.id, o.id, c.id
                order by d.posting_date, d.number
                limit :limit""")
                .param("organization", organizationId)
                .param("product", productId)
                .param("from", from)
                .param("to", to)
                .param("limit", limit)
                .query(DispatchedGoods.class)
                .list();
    }
}
