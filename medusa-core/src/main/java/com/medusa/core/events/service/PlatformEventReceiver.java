package com.medusa.core.events.service;

import com.medusa.contracts.events.ReceivedEvent;
import java.util.Map;
import java.util.Set;

/**
 * A receiver of the platform itself, for several event types and never switched off, such as the
 * one that hands events to webhooks. Its full name is {@code platform:<name>}. The payload is the
 * event's JSON as maps and lists.
 */
public interface PlatformEventReceiver {

    String MODULE_ID = "platform";

    String name();

    Set<String> types();

    void receive(ReceivedEvent<Map<String, Object>> event);
}
