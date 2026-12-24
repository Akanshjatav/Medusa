package com.medusa.core.webhooks.service;

import com.medusa.contracts.events.EventDefinition;
import com.medusa.contracts.events.PublishedEvents;
import com.medusa.core.webhooks.dto.WebhookEventResponse;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/** The event types that modules allow to leave the installation, by type. */
@Component
public class WebhookEvents {

    private final Map<String, WebhookEventResponse> byType;

    WebhookEvents(ObjectProvider<PublishedEvents> modules) {
        Map<String, WebhookEventResponse> found = new TreeMap<>();
        modules.orderedStream().forEach(module -> {
            for (EventDefinition event : module.events()) {
                if (found.put(event.type(), new WebhookEventResponse(event.type(), event.description(),
                        module.moduleId())) != null) {
                    throw new IllegalStateException("Two modules publish the event type " + event.type());
                }
            }
        });
        this.byType = Collections.unmodifiableMap(found);
    }

    public List<WebhookEventResponse> all() {
        return List.copyOf(byType.values());
    }

    boolean contains(String type) {
        return byType.containsKey(type);
    }
}
