package com.medusa.core.events.service;

import com.medusa.contracts.events.EventOutbox;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;

/**
 * Writes the event and one delivery for each receiver of its type in the caller's transaction, and
 * delivers them right after it commits (decision 58). The scheduled dispatcher picks up what that
 * misses, such as deliveries interrupted by a stop.
 */
@Component
class JdbcEventOutbox implements EventOutbox {

    static final JsonMapper JSON = JsonMapper.builder().build();

    private final JdbcClient jdbc;
    private final EventReceivers receivers;
    private final EventDispatcher dispatcher;
    private final Clock clock;

    JdbcEventOutbox(JdbcClient jdbc, EventReceivers receivers, EventDispatcher dispatcher, Clock clock) {
        this.jdbc = jdbc;
        this.receivers = receivers;
        this.dispatcher = dispatcher;
        this.clock = clock;
    }

    @Override
    public void publish(UUID organizationId, String type, Object payload) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Events are published in the transaction that causes them");
        }
        if (organizationId == null || type == null || type.isBlank() || type.length() > 100 || payload == null) {
            throw new IllegalArgumentException("An event needs an organization, a type of up to 100 characters"
                    + " and a payload");
        }
        UUID eventId = UUID.randomUUID();
        Timestamp now = Timestamp.from(Instant.now(clock));
        jdbc.sql("""
                insert into outbox_events (id, organization_id, type, payload, occurred_at)
                values (:id, :organization, :type, cast(:payload as jsonb), :now)""")
                .param("id", eventId).param("organization", organizationId).param("type", type)
                .param("payload", JSON.writeValueAsString(payload)).param("now", now)
                .update();
        List<UUID> deliveries = new ArrayList<>();
        for (String receiver : receivers.namesFor(type)) {
            UUID deliveryId = UUID.randomUUID();
            jdbc.sql("""
                    insert into event_deliveries (id, event_id, receiver, status, next_attempt_at)
                    values (:id, :event, :receiver, 'PENDING', :now)""")
                    .param("id", deliveryId).param("event", eventId).param("receiver", receiver).param("now", now)
                    .update();
            deliveries.add(deliveryId);
        }
        if (!deliveries.isEmpty()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status == STATUS_COMMITTED) {
                        dispatcher.deliver(deliveries);
                    }
                }
            });
        }
    }
}
