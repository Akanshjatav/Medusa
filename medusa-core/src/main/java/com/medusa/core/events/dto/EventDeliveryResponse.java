package com.medusa.core.events.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * One event's delivery to one receiver.
 *
 * @param receiver {@code moduleId:name}
 * @param status PENDING, DELIVERED, SKIPPED or STUCK
 * @param lastError why the last attempt failed, or why it was skipped
 */
public record EventDeliveryResponse(
        UUID id,
        UUID eventId,
        String type,
        Instant occurredAt,
        String receiver,
        String status,
        int attempts,
        Instant nextAttemptAt,
        String lastError,
        Instant finishedAt) {
}
