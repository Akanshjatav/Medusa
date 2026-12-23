package com.medusa.modules.procurement.service;

import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.inventory.api.ProductSummary;
import com.medusa.modules.inventory.api.ProductUnitSummary;
import com.medusa.modules.procurement.api.IncomingStock;
import com.medusa.modules.procurement.api.PurchaseSupply;
import com.medusa.modules.procurement.api.RaisedRequisition;
import com.medusa.modules.procurement.api.RequisitionDraft;
import com.medusa.modules.procurement.dto.RequisitionLineRequest;
import com.medusa.modules.procurement.dto.RequisitionRequest;
import com.medusa.modules.procurement.dto.RequisitionResponse;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Open orders and requisitions for planning, and requisitions it asks for (decision 48). */
@Component
class ProcurementSupply implements PurchaseSupply {

    private final JdbcClient jdbc;
    private final References references;
    private final RequisitionService requisitions;

    ProcurementSupply(JdbcClient jdbc, References references, RequisitionService requisitions) {
        this.jdbc = jdbc;
        this.references = references;
        this.requisitions = requisitions;
    }

    private record Open(UUID productId, UUID unitId, String kind, BigDecimal quantity) {
    }

    @Override
    @Transactional(readOnly = true)
    public List<IncomingStock> incoming(UUID organizationId, UUID warehouseId, Collection<UUID> productIds) {
        if (productIds.isEmpty()) {
            return List.of();
        }
        List<Open> open = jdbc.sql("""
                select l.product_id, l.unit_id, 'ORDER' as kind, sum(greatest(l.quantity - l.received_quantity, 0)) as quantity
                from procurement_purchase_order_lines l
                join procurement_purchase_orders o on o.id = l.purchase_order_id
                where o.organization_id = :organization and o.warehouse_id = :warehouse
                  and o.status in ('SUBMITTED', 'APPROVED', 'ORDERED', 'PARTLY_RECEIVED')
                  and l.product_id in (:products)
                group by l.product_id, l.unit_id
                union all
                select l.product_id, l.unit_id, 'REQUEST', sum(l.quantity)
                from procurement_requisition_lines l
                join procurement_requisitions r on r.id = l.requisition_id
                where r.organization_id = :organization and r.warehouse_id = :warehouse
                  and r.status in ('DRAFT', 'SUBMITTED', 'APPROVED')
                  and l.product_id in (:products)
                group by l.product_id, l.unit_id""")
                .param("organization", organizationId)
                .param("warehouse", warehouseId)
                .param("products", List.copyOf(productIds))
                .query(Open.class)
                .list();
        Map<UUID, ProductSummary> known = references.products(organizationId,
                open.stream().map(Open::productId).distinct().toList());
        Map<UUID, BigDecimal[]> sums = new HashMap<>();
        for (Open line : open) {
            ProductSummary product = known.get(line.productId());
            BigDecimal factor = product == null ? BigDecimal.ONE
                    : product.unit(line.unitId()).map(ProductUnitSummary::factor).orElse(BigDecimal.ONE);
            BigDecimal[] sum = sums.computeIfAbsent(line.productId(),
                    id -> new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO});
            int index = line.kind().equals("ORDER") ? 0 : 1;
            sum[index] = sum[index].add(line.quantity().multiply(factor));
        }
        return sums.entrySet().stream()
                .map(entry -> new IncomingStock(entry.getKey(), warehouseId, entry.getValue()[0], entry.getValue()[1]))
                .toList();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public RaisedRequisition raise(AuthenticatedUser caller, RequisitionDraft draft) {
        RequisitionResponse made = requisitions.create(caller, new RequisitionRequest(draft.warehouseId(),
                draft.neededBy(), draft.note(), draft.lines().stream()
                        .map(line -> new RequisitionLineRequest(line.productId(), line.unitId(), line.quantity(),
                                line.note()))
                        .toList()));
        return new RaisedRequisition(made.id(), made.number());
    }
}
