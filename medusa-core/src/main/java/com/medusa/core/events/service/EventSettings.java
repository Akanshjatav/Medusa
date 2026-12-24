package com.medusa.core.events.service;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param attempts deliveries to one receiver before the event is marked stuck
 * @param firstRetry wait before the second attempt; it doubles with each further attempt
 * @param longestRetry the longest wait between attempts
 * @param poll how often deliveries that are due are looked for, besides right after each commit
 */
@ConfigurationProperties("medusa.events")
public record EventSettings(Integer attempts, Duration firstRetry, Duration longestRetry, Duration poll) {

    public EventSettings {
        attempts = attempts == null ? 8 : attempts;
        firstRetry = firstRetry == null ? Duration.ofSeconds(10) : firstRetry;
        longestRetry = longestRetry == null ? Duration.ofHours(1) : longestRetry;
        poll = poll == null ? Duration.ofSeconds(10) : poll;
    }

    Duration waitAfter(int attemptsMade) {
        Duration wait = firstRetry.multipliedBy(1L << Math.min(attemptsMade - 1, 20));
        return wait.compareTo(longestRetry) > 0 ? longestRetry : wait;
    }
}
