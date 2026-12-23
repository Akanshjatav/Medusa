package com.medusa.modules.quality.service;

import com.medusa.contracts.module.ModuleStatus;
import com.medusa.modules.inventory.api.ProductLookup;
import com.medusa.modules.inventory.api.ProductSummary;
import com.medusa.modules.procurement.api.GoodsReceiptPosted;
import com.medusa.modules.quality.QualityModule;
import com.medusa.modules.quality.entity.Inspection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Holds the goods of a posted goods receipt for inspection, when their product must be inspected on
 * receipt, in the posting's transaction (decision 46). Other goods go straight into available stock,
 * as they do while Quality is not active.
 */
@Component
class ReceiptInspections {

    private final InspectionService inspections;
    private final ProductRuleService rules;
    private final ProductLookup products;
    private final ModuleStatus modules;

    ReceiptInspections(InspectionService inspections, ProductRuleService rules, ProductLookup products,
            ModuleStatus modules) {
        this.inspections = inspections;
        this.rules = rules;
        this.products = products;
        this.modules = modules;
    }

    @EventListener
    void posted(GoodsReceiptPosted posted) {
        if (!modules.isActive(QualityModule.ID)) {
            return;
        }
        UUID organizationId = posted.caller().organizationId();
        Set<UUID> inspected = rules.inspectedOnReceipt(organizationId,
                posted.lines().stream().map(GoodsReceiptPosted.Line::productId).collect(Collectors.toSet()));
        List<GoodsReceiptPosted.Line> held = posted.lines().stream()
                .filter(line -> inspected.contains(line.productId())).toList();
        if (held.isEmpty()) {
            return;
        }
        Map<UUID, ProductSummary> known = products.findAll(organizationId,
                held.stream().map(GoodsReceiptPosted.Line::productId).distinct().toList()).stream()
                .collect(Collectors.toMap(ProductSummary::id, Function.identity()));
        // Inspections count in base units, so a decision never splits a box.
        inspections.open(posted.caller(), new InspectionService.Arrival(Inspection.GOODS_RECEIPT, posted.receiptId(),
                posted.number(), "Received against " + posted.orderNumber(), posted.warehouseId(),
                held.stream().map(line -> {
                    ProductSummary product = known.get(line.productId());
                    return new InspectionService.Arrived(line.lineId(), line.productId(), product.baseUnitId(),
                            line.quantity().multiply(product.unit(line.unitId()).orElseThrow().factor()));
                }).toList()));
    }
}
