package com.medusa.modules.sales.service;

import com.medusa.contracts.organization.OrganizationCalendar;
import com.medusa.modules.sales.api.SalesQuantity;
import com.medusa.modules.sales.api.SalesReports;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Reads sales quantities for reports, through {@link SalesReports} (decision 60). */
@Component
class SalesQuantityReports implements SalesReports {

    private final JdbcClient jdbc;
    private final OrganizationCalendar calendar;

    SalesQuantityReports(JdbcClient jdbc, OrganizationCalendar calendar) {
        this.jdbc = jdbc;
        this.calendar = calendar;
    }

    @Override
    @Transactional(readOnly = true)
    public List<SalesQuantity> quantities(UUID organizationId, LocalDate from, LocalDate to, UUID customerId,
            UUID productId, int limit) {
        return jdbc.sql("""
                with moved as (
                    select o.customer_id, l.product_id, l.base_quantity as ordered, 0 as dispatched, 0 as returned
                    from sales_orders o
                    join sales_order_lines l on l.sales_order_id = o.id
                    where o.organization_id = :organization and o.status not in ('DRAFT', 'CANCELLED')
                      and cast(o.confirmed_at at time zone :zone as date) between :from and :to
                    union all
                    select o.customer_id, l.product_id, 0, l.quantity, 0
                    from sales_dispatches d
                    join sales_dispatch_lines l on l.dispatch_id = d.id
                    join sales_orders o on o.id = d.sales_order_id
                    where d.organization_id = :organization and d.status = 'POSTED'
                      and d.posting_date between :from and :to
                    union all
                    select o.customer_id, l.product_id, 0, 0, l.quantity
                    from sales_returns r
                    join sales_return_lines l on l.return_id = r.id
                    join sales_orders o on o.id = r.sales_order_id
                    where r.organization_id = :organization and r.status = 'POSTED'
                      and r.posting_date between :from and :to
                )
                select c.id as customer_id, c.code as customer_code, c.name as customer_name, m.product_id,
                       sum(m.ordered) as ordered, sum(m.dispatched) as dispatched, sum(m.returned) as returned
                from moved m
                join sales_customers c on c.id = m.customer_id
                where (cast(:customer as uuid) is null or m.customer_id = :customer)
                  and (cast(:product as uuid) is null or m.product_id = :product)
                group by c.id, m.product_id
                order by c.code, m.product_id
                limit :limit""")
                .param("organization", organizationId)
                .param("zone", calendar.timeZone(organizationId).getId())
                .param("from", from)
                .param("to", to)
                .param("customer", customerId)
                .param("product", productId)
                .param("limit", limit)
                .query(SalesQuantity.class)
                .list();
    }
}
