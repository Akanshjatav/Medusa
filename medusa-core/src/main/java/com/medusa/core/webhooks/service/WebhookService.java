package com.medusa.core.webhooks.service;

import com.medusa.core.audit.service.AuditService;
import com.medusa.core.authorization.PlatformPermissions;
import com.medusa.core.common.exception.ApiException;
import com.medusa.core.security.CurrentUser;
import com.medusa.core.webhooks.dto.WebhookDeliveryResponse;
import com.medusa.core.webhooks.dto.WebhookEventResponse;
import com.medusa.core.webhooks.dto.WebhookRequest;
import com.medusa.core.webhooks.dto.WebhookResponse;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** An organization's webhooks and their delivery log (decision 59). */
@Service
public class WebhookService {

    private static final int LOG_LIMIT = 200;

    private final JdbcClient jdbc;
    private final WebhookEvents events;
    private final WebhookProperties properties;
    private final WebhookSender sender;
    private final AuditService audit;
    private final Clock clock;
    private final AddressGuard guard;

    WebhookService(JdbcClient jdbc, WebhookEvents events, WebhookProperties properties, WebhookSender sender,
            AuditService audit, Clock clock) {
        this.jdbc = jdbc;
        this.events = events;
        this.properties = properties;
        this.sender = sender;
        this.audit = audit;
        this.clock = clock;
        this.guard = new AddressGuard(properties);
    }

    @PreAuthorize("hasAuthority('" + PlatformPermissions.WEBHOOK_MANAGE + "')")
    public List<WebhookEventResponse> eventTypes() {
        return events.all();
    }

    @PreAuthorize("hasAuthority('" + PlatformPermissions.WEBHOOK_MANAGE + "')")
    @Transactional(readOnly = true)
    public List<WebhookResponse> list(CurrentUser caller) {
        return jdbc.sql(SELECT + " where w.organization_id = :organization order by lower(w.name)")
                .param("organization", caller.organizationId())
                .query((row, number) -> response(row, null)).list();
    }

    @PreAuthorize("hasAuthority('" + PlatformPermissions.WEBHOOK_MANAGE + "')")
    @Transactional(readOnly = true)
    public WebhookResponse get(CurrentUser caller, UUID id) {
        return find(caller, id, null);
    }

    @PreAuthorize("hasAuthority('" + PlatformPermissions.WEBHOOK_MANAGE + "')")
    @Transactional
    public WebhookResponse create(CurrentUser caller, WebhookRequest request) {
        requireEnabled();
        check(request);
        UUID id = UUID.randomUUID();
        String secret = WebhookSigner.newSecret();
        Timestamp now = Timestamp.from(Instant.now(clock));
        try {
            jdbc.sql("""
                    insert into webhooks (id, organization_id, name, url, secret, active, created_at, updated_at)
                    values (:id, :organization, :name, :url, :secret, :active, :now, :now)""")
                    .param("id", id).param("organization", caller.organizationId())
                    .param("name", request.name().trim()).param("url", request.url().trim())
                    .param("secret", cipher().encrypt(secret)).param("active", request.active()).param("now", now)
                    .update();
        } catch (DuplicateKeyException exception) {
            throw nameTaken();
        }
        saveEvents(id, request.events());
        audit.record(caller, "webhook.created", target(id), request.name().trim());
        return find(caller, id, secret);
    }

    @PreAuthorize("hasAuthority('" + PlatformPermissions.WEBHOOK_MANAGE + "')")
    @Transactional
    public WebhookResponse update(CurrentUser caller, UUID id, WebhookRequest request) {
        find(caller, id, null);
        check(request);
        try {
            jdbc.sql("""
                    update webhooks set name = :name, url = :url, active = :active, updated_at = :now
                    where id = :id""")
                    .param("name", request.name().trim()).param("url", request.url().trim())
                    .param("active", request.active()).param("now", Timestamp.from(Instant.now(clock)))
                    .param("id", id).update();
        } catch (DuplicateKeyException exception) {
            throw nameTaken();
        }
        jdbc.sql("delete from webhook_events where webhook_id = :id").param("id", id).update();
        saveEvents(id, request.events());
        audit.record(caller, "webhook.changed", target(id), request.name().trim());
        return find(caller, id, null);
    }

    @PreAuthorize("hasAuthority('" + PlatformPermissions.WEBHOOK_MANAGE + "')")
    @Transactional
    public void delete(CurrentUser caller, UUID id) {
        WebhookResponse webhook = find(caller, id, null);
        jdbc.sql("delete from webhooks where id = :id").param("id", id).update();
        audit.record(caller, "webhook.deleted", target(id), webhook.name());
    }

    /** Replaces the secret at once; the receiver must start using the new one. */
    @PreAuthorize("hasAuthority('" + PlatformPermissions.WEBHOOK_MANAGE + "')")
    @Transactional
    public WebhookResponse newSecret(CurrentUser caller, UUID id) {
        requireEnabled();
        find(caller, id, null);
        String secret = WebhookSigner.newSecret();
        jdbc.sql("update webhooks set secret = :secret, updated_at = :now where id = :id")
                .param("secret", cipher().encrypt(secret)).param("now", Timestamp.from(Instant.now(clock)))
                .param("id", id).update();
        audit.record(caller, "webhook.secret-replaced", target(id), null);
        return find(caller, id, secret);
    }

    /** The newest 200 deliveries. */
    @PreAuthorize("hasAuthority('" + PlatformPermissions.WEBHOOK_MANAGE + "')")
    @Transactional(readOnly = true)
    public List<WebhookDeliveryResponse> deliveries(CurrentUser caller, UUID id) {
        find(caller, id, null);
        return jdbc.sql("""
                select d.id, d.event_id, e.type, e.occurred_at, d.status, d.attempts, d.status_code, d.response_ms,
                       d.last_error, d.response_excerpt, d.next_attempt_at, d.finished_at
                from webhook_deliveries d join outbox_events e on e.id = d.event_id
                where d.webhook_id = :id order by d.created_at desc, d.id limit :limit""")
                .param("id", id).param("limit", LOG_LIMIT)
                .query((row, number) -> new WebhookDeliveryResponse(row.getObject("id", UUID.class),
                        row.getObject("event_id", UUID.class), row.getString("type"),
                        instant(row, "occurred_at"), row.getString("status"), row.getInt("attempts"),
                        (Integer) row.getObject("status_code"), (Integer) row.getObject("response_ms"),
                        row.getString("last_error"), row.getString("response_excerpt"),
                        instant(row, "next_attempt_at"), instant(row, "finished_at")))
                .list();
    }

    /** Sends a failed delivery again, with a fresh count of tries. */
    @PreAuthorize("hasAuthority('" + PlatformPermissions.WEBHOOK_MANAGE + "')")
    public void retry(CurrentUser caller, UUID id, UUID deliveryId) {
        requireEnabled();
        find(caller, id, null);
        int changed = jdbc.sql("""
                update webhook_deliveries set status = 'PENDING', attempts = 0, next_attempt_at = :now,
                       finished_at = null
                where id = :delivery and webhook_id = :id and status = 'FAILED'""")
                .param("now", Timestamp.from(Instant.now(clock))).param("delivery", deliveryId).param("id", id)
                .update();
        if (changed == 0) {
            boolean exists = jdbc.sql("select count(*) from webhook_deliveries where id = :delivery and webhook_id = :id")
                    .param("delivery", deliveryId).param("id", id).query(Integer.class).single() > 0;
            throw exists
                    ? new ApiException(HttpStatus.CONFLICT, "DELIVERY_NOT_FAILED", "Only failed deliveries are sent again.")
                    : new ApiException(HttpStatus.NOT_FOUND, "DELIVERY_NOT_FOUND", "There is no such delivery.");
        }
        audit.record(caller, "webhook.delivery.retried", target(id), deliveryId.toString());
        sender.send(List.of(deliveryId));
    }

    private static final String SELECT = """
            select w.id, w.name, w.url, w.active, w.created_at, w.updated_at,
                   (select coalesce(string_agg(t.event_type, ',' order by t.event_type), '')
                    from webhook_events t where t.webhook_id = w.id) as events,
                   (select count(*) from webhook_deliveries d where d.webhook_id = w.id and d.status = 'FAILED')
                       as failed
            from webhooks w""";

    private WebhookResponse find(CurrentUser caller, UUID id, String secret) {
        return jdbc.sql(SELECT + " where w.id = :id and w.organization_id = :organization")
                .param("id", id).param("organization", caller.organizationId())
                .query((row, number) -> response(row, secret)).optional()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "WEBHOOK_NOT_FOUND", "There is no such webhook."));
    }

    private static WebhookResponse response(ResultSet row, String secret) throws SQLException {
        String events = row.getString("events");
        return new WebhookResponse(row.getObject("id", UUID.class), row.getString("name"), row.getString("url"),
                events.isEmpty() ? List.of() : List.of(events.split(",")), row.getBoolean("active"), secret,
                row.getLong("failed"), instant(row, "created_at"), instant(row, "updated_at"));
    }

    private void check(WebhookRequest request) {
        List<String> unknown = request.events().stream().filter(type -> !events.contains(type)).distinct().toList();
        if (!unknown.isEmpty()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "UNKNOWN_EVENT",
                    "These events cannot be sent: " + String.join(", ", unknown) + ".");
        }
        guard.problem(request.url().trim()).ifPresent(problem -> {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "WEBHOOK_URL_REFUSED", "The URL is refused. " + problem);
        });
    }

    private void saveEvents(UUID id, List<String> types) {
        types.stream().distinct().forEach(type -> jdbc.sql(
                        "insert into webhook_events (webhook_id, event_type) values (:id, :type)")
                .param("id", id).param("type", type).update());
    }

    private void requireEnabled() {
        if (!properties.enabled()) {
            throw new ApiException(HttpStatus.CONFLICT, "WEBHOOKS_OFF", "Webhooks are off here: set MEDUSA_WEBHOOK_KEY,"
                    + " at least " + WebhookProperties.MIN_KEY_LENGTH + " characters, and restart.");
        }
    }

    private SecretCipher cipher() {
        return new SecretCipher(properties.key());
    }

    private static ApiException nameTaken() {
        return new ApiException(HttpStatus.CONFLICT, "WEBHOOK_NAME_TAKEN", "Another webhook has this name.");
    }

    private static String target(UUID id) {
        return "webhook:" + id;
    }

    private static Instant instant(ResultSet row, String column) throws SQLException {
        Timestamp value = row.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
