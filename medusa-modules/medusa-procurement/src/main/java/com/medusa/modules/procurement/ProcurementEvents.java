package com.medusa.modules.procurement;

import com.medusa.contracts.events.EventDefinition;
import com.medusa.contracts.events.PublishedEvents;
import com.medusa.modules.procurement.api.GoodsReceiptPosted;
import java.util.List;
import org.springframework.stereotype.Component;

/** The events Procurement lets administrators send to other systems. */
@Component
class ProcurementEvents implements PublishedEvents {

    @Override
    public String moduleId() {
        return ProcurementModule.ID;
    }

    @Override
    public List<EventDefinition> events() {
        return List.of(new EventDefinition(GoodsReceiptPosted.OUTBOX_TYPE,
                "A goods receipt was posted: its goods were received into stock"));
    }
}
