package com.medusa.core.webhooks.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * One event sent, or to be sent, to one webhook.
 *
 * @param status PENDING, DELIVERED, FAILED or SKIPPED
 * @param statusCode the HTTP status of the last answer, or {@code null} when there was none
 * @param responseExcerpt the first 500 characters of the last answer
 */
public record WebhookDeliveryResponse(
        UUID id,
        UUID eventId,
        String eventType,
        Instant occurredAt,
        String status,
        int attempts,
        Integer statusCode,
        Integer responseMs,
        String lastError,
        String responseExcerpt,
        Instant nextAttemptAt,
        Instant finishedAt) {
}
