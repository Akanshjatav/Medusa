package com.medusa.core.events.service;

import com.medusa.core.audit.service.AuditService;
import com.medusa.core.authorization.PlatformPermissions;
import com.medusa.core.common.exception.ApiException;
import com.medusa.core.events.dto.EventDeliveryResponse;
import com.medusa.core.security.CurrentUser;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Shows an organization's event deliveries and delivers stuck ones again (decision 58). */
@Service
public class EventDeliveryService {

    private static final Set<String> STATUSES = Set.of("PENDING", "DELIVERED", "SKIPPED", "STUCK");
    private static final int LIMIT = 200;

    private final JdbcClient jdbc;
    private final EventDispatcher dispatcher;
    private final AuditService audit;
    private final Clock clock;

    EventDeliveryService(JdbcClient jdbc, EventDispatcher dispatcher, AuditService audit, Clock clock) {
        this.jdbc = jdbc;
        this.dispatcher = dispatcher;
        this.audit = audit;
        this.clock = clock;
    }

    /** The newest deliveries with the given status, at most 200. */
    @PreAuthorize("hasAuthority('" + PlatformPermissions.EVENT_READ + "')")
    @Transactional(readOnly = true)
    public List<EventDeliveryResponse> list(CurrentUser caller, String status) {
        if (!STATUSES.contains(status)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "UNKNOWN_STATUS",
                    "Status must be PENDING, DELIVERED, SKIPPED or STUCK.");
        }
        return jdbc.sql("""
                select d.id, e.id as event_id, e.type, e.occurred_at, d.receiver, d.status, d.attempts,
                       d.next_attempt_at, d.last_error, d.finished_at
                from event_deliveries d join outbox_events e on e.id = d.event_id
                where e.organization_id = :organization and d.status = :status
                order by e.occurred_at desc, d.id limit :limit""")
                .param("organization", caller.organizationId()).param("status", status).param("limit", LIMIT)
                .query((row, number) -> new EventDeliveryResponse(row.getObject("id", UUID.class),
                        row.getObject("event_id", UUID.class), row.getString("type"),
                        row.getTimestamp("occurred_at").toInstant(), row.getString("receiver"),
                        row.getString("status"), row.getInt("attempts"),
                        row.getTimestamp("next_attempt_at").toInstant(), row.getString("last_error"),
                        row.getTimestamp("finished_at") == null ? null : row.getTimestamp("finished_at").toInstant()))
                .list();
    }

    /** Makes a stuck delivery due now with a fresh count of attempts, and tries it once. */
    @PreAuthorize("hasAuthority('" + PlatformPermissions.EVENT_RETRY + "')")
    public void retry(CurrentUser caller, UUID deliveryId) {
        int changed = jdbc.sql("""
                update event_deliveries d set status = 'PENDING', attempts = 0, next_attempt_at = :now,
                       finished_at = null
                from outbox_events e
                where d.id = :id and e.id = d.event_id and e.organization_id = :organization
                  and d.status = 'STUCK'""")
                .param("now", Timestamp.from(Instant.now(clock))).param("id", deliveryId)
                .param("organization", caller.organizationId())
                .update();
        if (changed == 0) {
            boolean exists = jdbc.sql("""
                    select count(*) from event_deliveries d join outbox_events e on e.id = d.event_id
                    where d.id = :id and e.organization_id = :organization""")
                    .param("id", deliveryId).param("organization", caller.organizationId())
                    .query(Integer.class).single() > 0;
            throw exists
                    ? new ApiException(HttpStatus.CONFLICT, "DELIVERY_NOT_STUCK", "Only stuck deliveries are retried.")
                    : new ApiException(HttpStatus.NOT_FOUND, "DELIVERY_NOT_FOUND", "There is no such delivery.");
        }
        audit.record(caller, "event.delivery.retried", "event-delivery:" + deliveryId, null);
        dispatcher.deliver(List.of(deliveryId));
    }
}
