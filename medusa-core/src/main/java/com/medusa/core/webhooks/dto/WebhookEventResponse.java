package com.medusa.core.webhooks.dto;

/** An event type a webhook can receive, with the module that publishes it. */
public record WebhookEventResponse(String type, String description, String moduleId) {
}
