package com.medusa.core.webhooks.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Removes finished deliveries older than {@code medusa.webhooks.keep} (90 days), once an hour. */
@Component
class WebhookCleanup {

    private static final Logger log = LoggerFactory.getLogger(WebhookCleanup.class);

    private final JdbcClient jdbc;
    private final WebhookProperties properties;
    private final Clock clock;

    WebhookCleanup(JdbcClient jdbc, WebhookProperties properties, Clock clock) {
        this.jdbc = jdbc;
        this.properties = properties;
        this.clock = clock;
    }

    @Scheduled(initialDelayString = "PT5M", fixedDelayString = "PT1H")
    int removeOld() {
        int removed = jdbc.sql("delete from webhook_deliveries where finished_at < :before")
                .param("before", Timestamp.from(Instant.now(clock).minus(properties.keep())))
                .update();
        if (removed > 0) {
            log.info("Removed {} webhook deliveries older than {}", removed, properties.keep());
        }
        return removed;
    }
}
