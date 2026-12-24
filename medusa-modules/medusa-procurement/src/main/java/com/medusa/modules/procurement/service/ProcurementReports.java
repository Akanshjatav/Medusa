package com.medusa.modules.procurement.service;

import com.medusa.modules.procurement.api.PurchaseReports;
import com.medusa.modules.procurement.api.ReceivedValue;
import com.medusa.modules.procurement.api.SupplierSpend;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Reads posted goods receipts for reports, through {@link PurchaseReports} (decision 60). */
@Component
class ProcurementReports implements PurchaseReports {

    private final JdbcClient jdbc;

    ProcurementReports(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public List<SupplierSpend> spend(UUID organizationId, LocalDate from, LocalDate to, UUID supplierId, int limit) {
        return jdbc.sql("""
                select o.supplier_id, o.currency, count(distinct r.id) as receipts,
                       coalesce(sum(l.quantity * ol.unit_price), 0) as value,
                       count(*) filter (where ol.unit_price is null) as unpriced_lines
                from procurement_goods_receipts r
                join procurement_goods_receipt_lines l on l.goods_receipt_id = r.id
                join procurement_purchase_order_lines ol on ol.id = l.purchase_order_line_id
                join procurement_purchase_orders o on o.id = r.purchase_order_id
                where r.organization_id = :organization and r.status = 'POSTED'
                  and r.posting_date between :from and :to
                  and (cast(:supplier as uuid) is null or o.supplier_id = :supplier)
                group by o.supplier_id, o.currency
                order by o.supplier_id, o.currency
                limit :limit""")
                .param("organization", organizationId)
                .param("from", from)
                .param("to", to)
                .param("supplier", supplierId)
                .param("limit", limit)
                .query(SupplierSpend.class)
                .list();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ReceivedValue> received(UUID organizationId, Collection<UUID> productIds) {
        if (productIds.isEmpty()) {
            return List.of();
        }
        if (productIds.size() > 500) {
            throw new IllegalArgumentException("At most 500 products at a time");
        }
        return jdbc.sql("""
                select l.product_id, l.unit_id, o.currency, sum(l.quantity) as quantity,
                       sum(l.quantity * ol.unit_price) as value
                from procurement_goods_receipts r
                join procurement_goods_receipt_lines l on l.goods_receipt_id = r.id
                join procurement_purchase_order_lines ol on ol.id = l.purchase_order_line_id
                join procurement_purchase_orders o on o.id = r.purchase_order_id
                where r.organization_id = :organization and r.status = 'POSTED'
                  and ol.unit_price is not null and l.product_id in (:products)
                group by l.product_id, l.unit_id, o.currency""")
                .param("organization", organizationId)
                .param("products", productIds)
                .query(ReceivedValue.class)
                .list();
    }
}
