package com.medusa.core.webhooks.service;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sends webhook deliveries (decision 59). Each runs in its own transaction that locks the delivery,
 * posts the signed event and records the answer. A 2xx answer delivers it; anything else is tried
 * again later, waiting longer each time, until it fails for good. A crash after sending and before
 * recording sends it again, which is why every request carries the event's ID.
 */
@Component
public class WebhookSender {

    private static final Logger log = LoggerFactory.getLogger(WebhookSender.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final int BATCH = 50;
    private static final int KEPT_CHARACTERS = 500;

    private final JdbcClient jdbc;
    private final WebhookProperties properties;
    private final Clock clock;
    private final TransactionTemplate separate;
    private final AddressGuard guard;
    private final HttpClient http;

    /** Two threads: sending waits on other systems, and the scheduled run catches up on the rest. */
    private final ExecutorService background = Executors.newFixedThreadPool(2, Thread.ofPlatform()
            .name("webhooks-", 1).daemon().factory());

    WebhookSender(JdbcClient jdbc, WebhookProperties properties, Clock clock, PlatformTransactionManager transactions) {
        this.jdbc = jdbc;
        this.properties = properties;
        this.clock = clock;
        this.separate = new TransactionTemplate(transactions);
        this.separate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.guard = new AddressGuard(properties);
        this.http = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(properties.timeout())
                .build();
    }

    @Scheduled(initialDelayString = "${medusa.webhooks.poll:PT10S}", fixedDelayString = "${medusa.webhooks.poll:PT10S}")
    public void sendDue() {
        if (!properties.enabled()) {
            return;
        }
        List<UUID> due;
        do {
            due = jdbc.sql("""
                    select id from webhook_deliveries where status = 'PENDING' and next_attempt_at <= :now
                    order by next_attempt_at, id limit :batch""")
                    .param("now", Timestamp.from(Instant.now(clock))).param("batch", BATCH)
                    .query(UUID.class).list();
            send(due);
        } while (due.size() == BATCH);
    }

    /** Sends in the background, so the change that caused the events does not wait for other systems. */
    void sendSoon(List<UUID> deliveryIds) {
        background.execute(() -> send(deliveryIds));
    }

    @PreDestroy
    void stop() {
        background.shutdownNow();
    }

    /** Tries each delivery once if it is due; never throws. */
    public void send(List<UUID> deliveryIds) {
        if (!properties.enabled()) {
            log.warn("Webhooks are off: MEDUSA_WEBHOOK_KEY is not set, so {} deliveries wait", deliveryIds.size());
            return;
        }
        for (UUID id : deliveryIds) {
            try {
                separate.executeWithoutResult(status -> sendOne(id));
            } catch (RuntimeException failure) {
                log.warn("Webhook delivery {} could not be recorded", id, failure);
            }
        }
    }

    private void sendOne(UUID id) {
        Optional<Due> found = jdbc.sql("""
                select d.attempts, w.url, w.secret, w.active, e.id as event_id, e.type, e.occurred_at,
                       e.payload::text as payload, o.code as organization
                from webhook_deliveries d
                join webhooks w on w.id = d.webhook_id
                join outbox_events e on e.id = d.event_id
                join organizations o on o.id = e.organization_id
                where d.id = :id and d.status = 'PENDING' and d.next_attempt_at <= :now
                for update of d skip locked""")
                .param("id", id).param("now", Timestamp.from(Instant.now(clock)))
                .query((row, number) -> new Due(row.getInt("attempts"), row.getString("url"), row.getBytes("secret"),
                        row.getBoolean("active"), row.getObject("event_id", UUID.class), row.getString("type"),
                        row.getTimestamp("occurred_at").toInstant(), row.getString("payload"),
                        row.getString("organization")))
                .optional();
        if (found.isEmpty()) {
            return;
        }
        Due due = found.get();
        int attempt = due.attempts() + 1;
        if (!due.active()) {
            record(id, "SKIPPED", due.attempts(), null, null, "The webhook was off", null);
            return;
        }
        Optional<String> refused = guard.problem(due.url());
        if (refused.isPresent()) {
            failed(id, attempt, null, null, "The URL is refused. " + refused.get(), null);
            return;
        }
        String body = "{\"id\":" + JSON.writeValueAsString(due.eventId().toString())
                + ",\"type\":" + JSON.writeValueAsString(due.type())
                + ",\"occurredAt\":" + JSON.writeValueAsString(due.occurredAt().toString())
                + ",\"organization\":" + JSON.writeValueAsString(due.organization())
                + ",\"attempt\":" + attempt
                + ",\"data\":" + JSON.writeValueAsString(JSON.readTree(due.payload())) + "}";
        long started = System.nanoTime();
        try {
            String secret = new SecretCipher(properties.key()).decrypt(due.secret());
            long now = Instant.now(clock).getEpochSecond();
            HttpRequest request = HttpRequest.newBuilder(URI.create(due.url()))
                    .timeout(properties.timeout())
                    .header("Content-Type", "application/json")
                    .header("User-Agent", "MEDUSA-Webhooks/1")
                    .header("Medusa-Event-Id", due.eventId().toString())
                    .header("Medusa-Event-Type", due.type())
                    .header("Medusa-Signature", WebhookSigner.sign(secret, now, body))
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                    .build();
            HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
            int milliseconds = (int) ((System.nanoTime() - started) / 1_000_000);
            String excerpt = excerpt(response.body());
            if (response.statusCode() / 100 == 2) {
                record(id, "DELIVERED", attempt, response.statusCode(), milliseconds, null, excerpt);
            } else {
                failed(id, attempt, response.statusCode(), milliseconds, "The answer was HTTP " + response.statusCode(),
                        excerpt);
            }
        } catch (IOException | IllegalStateException | IllegalArgumentException exception) {
            int milliseconds = (int) ((System.nanoTime() - started) / 1_000_000);
            failed(id, attempt, null, milliseconds, describe(exception), null);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            failed(id, attempt, null, null, "Sending was interrupted", null);
        }
    }

    private void failed(UUID id, int attempt, Integer statusCode, Integer milliseconds, String error, String excerpt) {
        boolean last = attempt >= properties.attempts();
        jdbc.sql("""
                update webhook_deliveries set status = :status, attempts = :attempts, status_code = :code,
                       response_ms = :ms, last_error = :error, response_excerpt = :excerpt,
                       next_attempt_at = :next, finished_at = :finished where id = :id""")
                .param("status", last ? "FAILED" : "PENDING").param("attempts", attempt).param("code", statusCode)
                .param("ms", milliseconds).param("error", cut(error, 1000)).param("excerpt", excerpt)
                .param("next", Timestamp.from(Instant.now(clock).plus(properties.waitAfter(attempt))))
                .param("finished", last ? Timestamp.from(Instant.now(clock)) : null)
                .param("id", id).update();
        if (last) {
            log.error("Webhook delivery {} failed for good after {} tries: {}", id, attempt, error);
        }
    }

    private void record(UUID id, String status, int attempts, Integer statusCode, Integer milliseconds, String note,
            String excerpt) {
        jdbc.sql("""
                update webhook_deliveries set status = :status, attempts = :attempts, status_code = :code,
                       response_ms = :ms, last_error = :note, response_excerpt = :excerpt, finished_at = :now
                where id = :id""")
                .param("status", status).param("attempts", attempts).param("code", statusCode).param("ms", milliseconds)
                .param("note", note).param("excerpt", excerpt).param("now", Timestamp.from(Instant.now(clock)))
                .param("id", id).update();
    }

    /** The first 500 characters of the answer, reading no more than needed. */
    private static String excerpt(InputStream body) throws IOException {
        try (body) {
            String text = new String(body.readNBytes(KEPT_CHARACTERS * 4), StandardCharsets.UTF_8);
            return text.isEmpty() ? null : cut(text, KEPT_CHARACTERS);
        }
    }

    private static String describe(Exception exception) {
        String kind = exception instanceof java.net.http.HttpTimeoutException ? "No answer in time"
                : exception instanceof java.net.ConnectException ? "Could not connect" : null;
        String message = exception.getMessage() == null ? exception.getClass().getSimpleName() : exception.getMessage();
        return kind == null ? message : kind + ": " + message;
    }

    private static String cut(String text, int length) {
        return text == null || text.length() <= length ? text : text.substring(0, length);
    }

    private record Due(int attempts, String url, byte[] secret, boolean active, UUID eventId, String type,
            Instant occurredAt, String payload, String organization) {
    }
}
