package com.medusa.core.system.service;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import java.time.Duration;
import java.time.Instant;
import java.util.function.Supplier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Gauges over the whole instance, read when the metrics are scraped (decision 61): event and
 * webhook deliveries by status, and the age of the newest backup. Each is one small count.
 */
@Component
class PlatformMetrics implements MeterBinder {

    private final JdbcClient jdbc;

    PlatformMetrics(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void bindTo(MeterRegistry registry) {
        for (String status : new String[] {"PENDING", "STUCK"}) {
            gauge(registry, "medusa.events.deliveries", "Event deliveries waiting or stuck", status,
                    () -> count("select count(*) from event_deliveries where status = '" + status + "'"));
        }
        for (String status : new String[] {"PENDING", "FAILED"}) {
            gauge(registry, "medusa.webhooks.deliveries", "Webhook deliveries waiting or failed for good", status,
                    () -> count("select count(*) from webhook_deliveries where status = '" + status + "'"));
        }
        Gauge.builder("medusa.backup.age", this, PlatformMetrics::backupAgeSeconds)
                .description("Seconds since the newest backup recorded by ops/backup.sh; -1 when there is none")
                .baseUnit("seconds")
                .register(registry);
    }

    private static void gauge(MeterRegistry registry, String name, String description, String status,
            Supplier<Double> value) {
        Gauge.builder(name, value)
                .description(description)
                .tag("status", status.toLowerCase())
                .register(registry);
    }

    private double count(String sql) {
        try {
            return jdbc.sql(sql).query(Long.class).single();
        } catch (RuntimeException e) {
            return Double.NaN;
        }
    }

    private double backupAgeSeconds() {
        try {
            return jdbc.sql("select max(finished_at) from backup_runs").query(java.sql.Timestamp.class).optional()
                    .map(last -> (double) Duration.between(last.toInstant(), Instant.now()).toSeconds())
                    .orElse(-1.0);
        } catch (RuntimeException e) {
            return Double.NaN;
        }
    }
}
