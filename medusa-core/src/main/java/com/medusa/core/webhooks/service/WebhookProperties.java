package com.medusa.core.webhooks.service;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Webhooks (decision 59).
 *
 * @param key from {@code MEDUSA_WEBHOOK_KEY}, at least 32 characters; secrets are stored encrypted
 *     with it. Without it, webhooks cannot be created and nothing is sent.
 * @param allowPrivate sends to addresses inside the network and over plain http; dev only
 * @param allowedHosts host names that may be inside the network, such as an on-site server
 * @param timeout how long one request may take, from connecting to the last byte of the answer
 * @param attempts tries before a delivery fails for good
 * @param firstRetry wait before the second try; it doubles with each further try
 * @param longestRetry the longest wait between tries
 * @param keep how long the delivery log is kept
 * @param poll how often due deliveries are looked for, besides right after each event
 */
@ConfigurationProperties("medusa.webhooks")
public record WebhookProperties(String key, Boolean allowPrivate, List<String> allowedHosts, Duration timeout,
        Integer attempts, Duration firstRetry, Duration longestRetry, Duration keep, Duration poll) {

    static final int MIN_KEY_LENGTH = 32;

    public WebhookProperties {
        allowPrivate = allowPrivate != null && allowPrivate;
        allowedHosts = allowedHosts == null ? List.of()
                : allowedHosts.stream().map(host -> host.trim().toLowerCase()).filter(host -> !host.isEmpty()).toList();
        timeout = timeout == null ? Duration.ofSeconds(10) : timeout;
        attempts = attempts == null ? 8 : attempts;
        firstRetry = firstRetry == null ? Duration.ofSeconds(10) : firstRetry;
        longestRetry = longestRetry == null ? Duration.ofHours(1) : longestRetry;
        keep = keep == null ? Duration.ofDays(90) : keep;
        poll = poll == null ? Duration.ofSeconds(10) : poll;
    }

    public boolean enabled() {
        return key != null && key.length() >= MIN_KEY_LENGTH;
    }

    Duration waitAfter(int attemptsMade) {
        Duration wait = firstRetry.multipliedBy(1L << Math.min(attemptsMade - 1, 20));
        return wait.compareTo(longestRetry) > 0 ? longestRetry : wait;
    }
}
