package com.medusa.application;

import static com.medusa.application.TestApi.PASSWORD;
import static com.medusa.application.TestApi.assertProblem;
import static com.medusa.application.TestApi.call;
import static com.medusa.application.TestApi.get;
import static com.medusa.application.TestApi.json;
import static com.medusa.application.TestApi.token;
import static org.assertj.core.api.Assertions.assertThat;

import com.medusa.contracts.events.EventOutbox;
import com.medusa.core.webhooks.service.WebhookSender;
import com.medusa.core.webhooks.service.WebhookSigner;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;

/**
 * Proves that events reach webhooks signed, in the background, with retries and a log
 * (decision 59). The dev profile lets webhooks reach this machine. Skipped without Docker.
 */
@Testcontainers(disabledWithoutDocker = true)
class WebhookIT {

    private static final String WEBHOOKS = "/api/v1/platform/webhooks";
    private static final String TYPE = "procurement.goods-receipt.posted";

    @Container
    static final PostgreSQLContainer POSTGRES = TestInstance.postgres();

    private record Received(Map<String, List<String>> headers, String body) {
    }

    private static final BlockingQueue<Received> RECEIVED = new LinkedBlockingQueue<>();
    private static final AtomicInteger STATUS = new AtomicInteger(200);
    private static HttpServer server;

    @BeforeAll
    static void receiver() throws Exception {
        System.setProperty("medusa.events.poll", "PT1H");
        System.setProperty("medusa.webhooks.poll", "PT1H");
        System.setProperty("medusa.webhooks.first-retry", "PT0S");
        System.setProperty("medusa.webhooks.attempts", "2");
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/hook", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            RECEIVED.add(new Received(Map.copyOf(exchange.getRequestHeaders()), body));
            byte[] answer = "thanks".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(STATUS.get(), answer.length);
            exchange.getResponseBody().write(answer);
            exchange.close();
        });
        server.start();
    }

    @AfterAll
    static void stop() {
        server.stop(0);
        for (String key : List.of("medusa.events.poll", "medusa.webhooks.poll", "medusa.webhooks.first-retry",
                "medusa.webhooks.attempts")) {
            System.clearProperty(key);
        }
    }

    @Test
    void sendsSignedEventsRetriesAndKeepsALog() throws Exception {
        try (ConfigurableApplicationContext app = TestInstance.startDevelopment(POSTGRES, "acme")) {
            String admin = token(app);
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/hook";

            assertThat(json(get(app, WEBHOOKS + "/events", admin)).toString())
                    .contains(TYPE, "sales.return.posted", "medusa-procurement");
            assertProblem(call(app, "POST", WEBHOOKS, admin, webhook("Bad", url, "sales.order.lost")), 422,
                    "UNKNOWN_EVENT");
            assertProblem(call(app, "POST", WEBHOOKS, admin, webhook("Bad", "ftp://example.com/x", TYPE)), 422,
                    "WEBHOOK_URL_REFUSED");

            JsonNode created = json(call(app, "POST", WEBHOOKS, admin, webhook("Partner ERP", url, TYPE)));
            String id = created.get("id").asString();
            String secret = created.get("secret").asString();
            assertThat(secret).startsWith("whsec_");
            assertThat(json(get(app, WEBHOOKS + "/" + id, admin)).get("secret").isNull()).isTrue();
            assertThat(json(get(app, WEBHOOKS, admin)).toString()).doesNotContain(secret);
            byte[] stored = app.getBean(JdbcClient.class).sql("select secret from webhooks where id = :id")
                    .param("id", UUID.fromString(id)).query(byte[].class).single();
            assertThat(new String(stored, StandardCharsets.ISO_8859_1)).doesNotContain(secret);
            assertProblem(call(app, "POST", WEBHOOKS, admin, webhook("Partner ERP", url, TYPE)), 409,
                    "WEBHOOK_NAME_TAKEN");

            // Sent in the background after the event's commit, signed with the secret.
            UUID first = publish(app, "GR-00001");
            Received request = next();
            assertThat(request.body()).contains("\"id\":\"" + first + "\"", "\"type\":\"" + TYPE + "\"",
                    "\"organization\":\"default\"", "\"number\":\"GR-00001\"", "\"attempt\":1");
            assertThat(header(request, "Medusa-Event-Id")).isEqualTo(first.toString());
            assertThat(header(request, "Medusa-Event-Type")).isEqualTo(TYPE);
            String signature = header(request, "Medusa-Signature");
            long time = Long.parseLong(signature.substring(2, signature.indexOf(',')));
            assertThat(time).isCloseTo(Instant.now().getEpochSecond(), org.assertj.core.data.Offset.offset(60L));
            assertThat(signature).isEqualTo(WebhookSigner.sign(secret, time, request.body()));
            awaitStatus(app, admin, id, first, "DELIVERED");
            JsonNode log = json(get(app, WEBHOOKS + "/" + id + "/deliveries", admin)).get(0);
            assertThat(log.get("statusCode").asInt()).isEqualTo(200);
            assertThat(log.get("responseExcerpt").asString()).isEqualTo("thanks");

            // A failing receiver is tried again, then the delivery fails until someone sends it again.
            STATUS.set(500);
            UUID second = publish(app, "GR-00002");
            next();
            awaitStatus(app, admin, id, second, "PENDING");
            app.getBean(WebhookSender.class).sendDue();
            next();
            JsonNode failed = delivery(app, admin, id, second);
            assertThat(failed.get("status").asString()).isEqualTo("FAILED");
            assertThat(failed.get("attempts").asInt()).isEqualTo(2);
            assertThat(failed.get("lastError").asString()).isEqualTo("The answer was HTTP 500");
            assertThat(json(get(app, WEBHOOKS + "/" + id, admin)).get("failedDeliveries").asInt()).isEqualTo(1);

            STATUS.set(204);
            String retry = WEBHOOKS + "/" + id + "/deliveries/" + failed.get("id").asString() + "/retry";
            assertThat(call(app, "POST", retry, admin, null).statusCode()).isEqualTo(204);
            assertThat(next().body()).contains("\"attempt\":1");
            assertThat(delivery(app, admin, id, second).get("status").asString()).isEqualTo("DELIVERED");
            assertProblem(call(app, "POST", retry, admin, null), 409, "DELIVERY_NOT_FAILED");

            // A new secret signs from then on; a webhook that is off gets nothing.
            String newSecret = json(call(app, "POST", WEBHOOKS + "/" + id + "/secret", admin, null))
                    .get("secret").asString();
            assertThat(newSecret).isNotEqualTo(secret);
            publish(app, "GR-00003");
            Received signed = next();
            String header = header(signed, "Medusa-Signature");
            assertThat(header).isEqualTo(WebhookSigner.sign(newSecret,
                    Long.parseLong(header.substring(2, header.indexOf(','))), signed.body()));

            Map<String, Object> off = webhook("Partner ERP", url, TYPE);
            off.put("active", false);
            assertThat(call(app, "PUT", WEBHOOKS + "/" + id, admin, off).statusCode()).isEqualTo(200);
            publish(app, "GR-00004");
            assertThat(RECEIVED.poll(2, TimeUnit.SECONDS)).isNull();
            assertThat(json(get(app, WEBHOOKS + "/" + id + "/deliveries", admin)).size()).isEqualTo(3);

            // Other people need the permission; deleting removes the log.
            assertThat(call(app, "POST", "/api/v1/platform/users", admin,
                    Map.of("username", "sam", "email", "sam@example.com", "password", PASSWORD)).statusCode())
                    .isEqualTo(201);
            assertProblem(get(app, WEBHOOKS, token(app, "sam")), 403, "ACCESS_DENIED");
            assertThat(call(app, "DELETE", WEBHOOKS + "/" + id, admin, null).statusCode()).isEqualTo(204);
            assertProblem(get(app, WEBHOOKS + "/" + id, admin), 404, "WEBHOOK_NOT_FOUND");
            assertThat(app.getBean(JdbcClient.class).sql("select count(*) from webhook_deliveries")
                    .query(Integer.class).single()).isZero();
        }
    }

    private static Map<String, Object> webhook(String name, String url, String type) {
        return new java.util.HashMap<>(Map.of("name", name, "url", url, "events", List.of(type), "active", true));
    }

    private static UUID publish(ConfigurableApplicationContext app, String number) {
        UUID organization = app.getBean(JdbcClient.class).sql("select id from organizations order by created_at limit 1")
                .query(UUID.class).single();
        new TransactionTemplate(app.getBean(PlatformTransactionManager.class)).executeWithoutResult(status ->
                app.getBean(EventOutbox.class).publish(organization, TYPE, Map.of("number", number)));
        return app.getBean(JdbcClient.class).sql("select id from outbox_events where payload ->> 'number' = :number")
                .param("number", number).query(UUID.class).single();
    }

    private static Received next() throws InterruptedException {
        Received received = RECEIVED.poll(15, TimeUnit.SECONDS);
        assertThat(received).as("a request to the webhook").isNotNull();
        return received;
    }

    private static String header(Received request, String name) {
        return request.headers().entrySet().stream()
                .filter(entry -> entry.getKey().equalsIgnoreCase(name))
                .findFirst().orElseThrow().getValue().getFirst();
    }

    private static JsonNode delivery(ConfigurableApplicationContext app, String admin, String id, UUID eventId)
            throws Exception {
        return json(get(app, WEBHOOKS + "/" + id + "/deliveries", admin)).valueStream()
                .filter(item -> item.get("eventId").asString().equals(eventId.toString()))
                .findFirst().orElseThrow();
    }

    private static void awaitStatus(ConfigurableApplicationContext app, String admin, String id, UUID eventId,
            String status) throws Exception {
        Instant end = Instant.now().plus(Duration.ofSeconds(10));
        while (!delivery(app, admin, id, eventId).get("status").asString().equals(status)) {
            assertThat(Instant.now()).as("delivery " + status).isBefore(end);
            Thread.sleep(100);
        }
    }
}
