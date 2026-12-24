package com.medusa.core.webhooks.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * @param events event types, at least one
 * @param active whether events are sent now
 */
public record WebhookRequest(
        @NotBlank @Size(max = 100) String name,
        @NotBlank @Size(max = 2000) String url,
        @NotNull @Size(min = 1, max = 50) List<@NotBlank String> events,
        boolean active) {
}
