package com.medusa.modules.quality.service;

import com.medusa.contracts.module.ModuleStatus;
import com.medusa.modules.quality.QualityModule;
import com.medusa.modules.quality.entity.Inspection;
import com.medusa.modules.sales.api.ReturnPosted;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Holds the goods of each posted customer return for inspection, in the posting's transaction
 * (decision 45). While Quality is not active, returned goods go straight into available stock.
 */
@Component
class ReturnInspections {

    private final InspectionService inspections;
    private final ModuleStatus modules;

    ReturnInspections(InspectionService inspections, ModuleStatus modules) {
        this.inspections = inspections;
        this.modules = modules;
    }

    @EventListener
    void posted(ReturnPosted posted) {
        if (!modules.isActive(QualityModule.ID)) {
            return;
        }
        inspections.open(posted.caller(), new InspectionService.Arrival(Inspection.CUSTOMER_RETURN,
                posted.returnId(), posted.number(), "Returned against " + posted.orderNumber(), posted.warehouseId(),
                posted.lines().stream().map(line -> new InspectionService.Arrived(line.lineId(), line.productId(),
                        line.baseUnitId(), line.quantity())).toList()));
    }
}
