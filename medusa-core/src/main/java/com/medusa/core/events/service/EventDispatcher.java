package com.medusa.core.events.service;

import com.medusa.contracts.events.EventReceiver;
import com.medusa.contracts.events.ReceivedEvent;
import com.medusa.contracts.module.ModuleStatus;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Delivers events to their receivers (decision 58). Each delivery runs in a transaction of its own
 * that locks the delivery row, calls the receiver and marks the delivery done, so the receiver's
 * database work and the mark commit or roll back together. A failure is counted in a second
 * transaction and tried again later, waiting longer each time, until it is marked stuck.
 */
@Component
public class EventDispatcher {

    private static final Logger log = LoggerFactory.getLogger(EventDispatcher.class);
    private static final int BATCH = 100;

    private final JdbcClient jdbc;
    private final EventReceivers receivers;
    private final ModuleStatus modules;
    private final EventSettings settings;
    private final Clock clock;
    private final TransactionTemplate separate;

    EventDispatcher(JdbcClient jdbc, EventReceivers receivers, ModuleStatus modules, EventSettings settings,
            Clock clock, PlatformTransactionManager transactions) {
        this.jdbc = jdbc;
        this.receivers = receivers;
        this.modules = modules;
        this.settings = settings;
        this.clock = clock;
        this.separate = new TransactionTemplate(transactions);
        this.separate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** Delivers what is due, oldest first, in batches until nothing due is left. */
    @Scheduled(initialDelayString = "${medusa.events.poll:PT10S}", fixedDelayString = "${medusa.events.poll:PT10S}")
    public void deliverDue() {
        List<UUID> due;
        do {
            due = jdbc.sql("""
                    select id from event_deliveries where status = 'PENDING' and next_attempt_at <= :now
                    order by next_attempt_at, id limit :batch""")
                    .param("now", Timestamp.from(Instant.now(clock))).param("batch", BATCH)
                    .query(UUID.class).list();
            deliver(due);
        } while (due.size() == BATCH);
    }

    /** Tries each delivery once if it is due; never throws. */
    public void deliver(List<UUID> deliveryIds) {
        for (UUID id : deliveryIds) {
            try {
                deliverOne(id);
            } catch (RuntimeException failure) {
                log.warn("Event delivery {} failed", id, failure);
                separate.executeWithoutResult(status -> failed(id, failure));
            }
        }
    }

    private void deliverOne(UUID id) {
        separate.executeWithoutResult(status -> {
            Optional<Due> found = jdbc.sql("""
                    select d.receiver, d.attempts, e.id as event_id, e.organization_id, e.type, e.occurred_at,
                           e.payload::text as payload
                    from event_deliveries d join outbox_events e on e.id = d.event_id
                    where d.id = :id and d.status = 'PENDING' and d.next_attempt_at <= :now
                    for update of d skip locked""")
                    .param("id", id).param("now", Timestamp.from(Instant.now(clock)))
                    .query((row, number) -> new Due(row.getString("receiver"), row.getInt("attempts"),
                            row.getObject("event_id", UUID.class), row.getObject("organization_id", UUID.class),
                            row.getString("type"), row.getTimestamp("occurred_at").toInstant(),
                            row.getString("payload")))
                    .optional();
            if (found.isEmpty()) {
                return;
            }
            Due due = found.get();
            Optional<EventReceiver<?>> receiver = receivers.find(due.receiver());
            if (receiver.isEmpty()) {
                finish(id, "SKIPPED", due.attempts(), "The receiver is no longer part of the application");
            } else if (!receiver.get().moduleId().equals(PlatformEventReceiver.MODULE_ID)
                    && !modules.isActive(receiver.get().moduleId())) {
                finish(id, "SKIPPED", due.attempts(), "Its module was off");
            } else {
                receive(receiver.get(), due);
                finish(id, "DELIVERED", due.attempts() + 1, null);
            }
        });
    }

    private static <T> void receive(EventReceiver<T> receiver, Due due) {
        T payload = JdbcEventOutbox.JSON.readValue(due.payload(), receiver.payloadType());
        receiver.receive(new ReceivedEvent<>(due.eventId(), due.organizationId(), due.type(), due.occurredAt(),
                due.attempts() + 1, payload));
    }

    private void finish(UUID id, String status, int attempts, String note) {
        jdbc.sql("""
                update event_deliveries set status = :status, attempts = :attempts, last_error = :note,
                       finished_at = :now where id = :id""")
                .param("status", status).param("attempts", attempts).param("note", note)
                .param("now", Timestamp.from(Instant.now(clock))).param("id", id)
                .update();
    }

    private void failed(UUID id, RuntimeException failure) {
        Integer attempts = jdbc.sql("select attempts from event_deliveries where id = :id and status = 'PENDING'"
                        + " for update")
                .param("id", id).query(Integer.class).optional().orElse(null);
        if (attempts == null) {
            return;
        }
        int made = attempts + 1;
        String error = String.valueOf(failure.getMessage() == null ? failure.getClass().getSimpleName()
                : failure.getMessage());
        error = error.length() > 1000 ? error.substring(0, 1000) : error;
        Instant now = Instant.now(clock);
        boolean stuck = made >= settings.attempts();
        jdbc.sql("""
                update event_deliveries set attempts = :attempts, last_error = :error, status = :status,
                       next_attempt_at = :next, finished_at = :finished where id = :id""")
                .param("attempts", made).param("error", error).param("status", stuck ? "STUCK" : "PENDING")
                .param("next", Timestamp.from(now.plus(settings.waitAfter(made))))
                .param("finished", stuck ? Timestamp.from(now) : null)
                .param("id", id)
                .update();
        if (stuck) {
            log.error("Event delivery {} is stuck after {} attempts: {}", id, made, error);
        }
    }

    private record Due(String receiver, int attempts, UUID eventId, UUID organizationId, String type,
            Instant occurredAt, String payload) {
    }
}
