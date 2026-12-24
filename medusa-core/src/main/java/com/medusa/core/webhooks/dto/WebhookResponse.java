package com.medusa.core.webhooks.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * @param secret only in the answer that creates the webhook or makes a new secret; never again
 * @param failedDeliveries deliveries that failed for good, in the log
 */
public record WebhookResponse(
        UUID id,
        String name,
        String url,
        List<String> events,
        boolean active,
        String secret,
        long failedDeliveries,
        Instant createdAt,
        Instant updatedAt) {
}
