package com.medusa.contracts.events;

import java.util.List;

/**
 * The event types a module publishes and allows to leave the installation through webhooks, as a
 * Spring bean. Their payloads are sent as they are written to the outbox, so they must hold nothing
 * that may not leave the installation. Since contract 1.8.
 */
public interface PublishedEvents {

    String moduleId();

    List<EventDefinition> events();
}
