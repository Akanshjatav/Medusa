package com.medusa.core.webhooks.service;

import com.medusa.contracts.events.ReceivedEvent;
import com.medusa.core.events.service.PlatformEventReceiver;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Receives every event that modules let leave the installation and adds one delivery for each
 * active webhook of the event's organization that wants it, then sends them in the background once
 * that is committed.
 * A repeated delivery of the same event adds nothing (decision 59).
 */
@Component
class WebhookFanOut implements PlatformEventReceiver {

    private final JdbcClient jdbc;
    private final WebhookSender sender;
    private final Set<String> types;
    private final Clock clock;

    WebhookFanOut(JdbcClient jdbc, WebhookSender sender, WebhookEvents events, Clock clock) {
        this.jdbc = jdbc;
        this.sender = sender;
        this.types = events.all().stream().map(event -> event.type()).collect(Collectors.toUnmodifiableSet());
        this.clock = clock;
    }

    @Override
    public String name() {
        return "webhooks";
    }

    @Override
    public Set<String> types() {
        return types;
    }

    @Override
    public void receive(ReceivedEvent<Map<String, Object>> event) {
        Timestamp now = Timestamp.from(Instant.now(clock));
        List<UUID> added = jdbc.sql("""
                insert into webhook_deliveries (id, webhook_id, event_id, status, next_attempt_at, created_at)
                select gen_random_uuid(), w.id, :event, 'PENDING', :now, :now
                from webhooks w join webhook_events t on t.webhook_id = w.id
                where w.organization_id = :organization and w.active and t.event_type = :type
                on conflict (webhook_id, event_id) do nothing
                returning id""")
                .param("event", event.id()).param("now", now).param("organization", event.organizationId())
                .param("type", event.type())
                .query(UUID.class).list();
        if (!added.isEmpty()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status == STATUS_COMMITTED) {
                        sender.sendSoon(added);
                    }
                }
            });
        }
    }
}
