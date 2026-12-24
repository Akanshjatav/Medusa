package com.medusa.modules.sales;

import com.medusa.contracts.events.EventDefinition;
import com.medusa.contracts.events.PublishedEvents;
import com.medusa.modules.sales.api.ReturnPosted;
import java.util.List;
import org.springframework.stereotype.Component;

/** The events Sales lets administrators send to other systems. */
@Component
class SalesEvents implements PublishedEvents {

    @Override
    public String moduleId() {
        return SalesModule.ID;
    }

    @Override
    public List<EventDefinition> events() {
        return List.of(new EventDefinition(ReturnPosted.OUTBOX_TYPE,
                "A customer return was posted: its goods were received back into stock"));
    }
}
