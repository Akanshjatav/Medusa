package com.medusa.contracts.events;

import java.time.Instant;
import java.util.UUID;

/**
 * One event as a receiver gets it.
 *
 * @param id the same for every delivery of this event, also when it is delivered again
 * @param attempt 1 for the first delivery to this receiver, more when it is tried again
 */
public record ReceivedEvent<T>(
        UUID id, UUID organizationId, String type, Instant occurredAt, int attempt, T payload) {
}
