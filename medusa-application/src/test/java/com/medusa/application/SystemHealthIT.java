package com.medusa.application;

import static com.medusa.application.TestApi.PASSWORD;
import static com.medusa.application.TestApi.assertProblem;
import static com.medusa.application.TestApi.call;
import static com.medusa.application.TestApi.get;
import static com.medusa.application.TestApi.json;
import static com.medusa.application.TestApi.token;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;

/**
 * Health and metrics (decision 61): the main port says only up or down, the management port has
 * details and Prometheus metrics, and the System health page tells admins what needs a look.
 * Skipped without Docker.
 */
@Testcontainers(disabledWithoutDocker = true)
class SystemHealthIT {

    private static final String HEALTH = "/api/v1/platform/system/health";
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    @Container
    static final PostgreSQLContainer POSTGRES = TestInstance.postgres();

    @Test
    void healthAndMetricsSayWhatNeedsALook() throws Exception {
        try (ConfigurableApplicationContext app = TestInstance.startDevelopment(POSTGRES, "acme")) {
            JdbcClient jdbc = app.getBean(JdbcClient.class);
            String admin = token(app);

            // The main port: up or down only, for anyone.
            HttpResponse<String> health = TestApi.send(TestApi.request(app, "/actuator/health").GET());
            assertThat(health.statusCode()).isEqualTo(200);
            assertThat(json(health).get("status").asString()).isEqualTo("UP");
            assertThat(json(health).has("components")).isFalse();
            assertThat(TestApi.send(TestApi.request(app, "/livez").GET()).statusCode()).isEqualTo(200);
            assertThat(TestApi.send(TestApi.request(app, "/readyz").GET()).statusCode()).isEqualTo(200);
            assertThat(TestApi.send(TestApi.request(app, "/actuator/prometheus").GET()).statusCode()).isNotEqualTo(200);

            // The management port: details and metrics, without a login.
            JsonNode details = json(management(app, "/actuator/health"));
            assertThat(details.get("components").get("db").get("status").asString()).isEqualTo("UP");
            assertThat(TestApi.login(app, "admin", "wrong-password").statusCode()).isEqualTo(401);
            get(app, "/api/v1/platform/modules", admin);
            String metrics = management(app, "/actuator/prometheus").body();
            assertThat(metrics).contains(
                    "medusa_events_deliveries{instance=\"acme\",status=\"stuck\"} 0.0",
                    "medusa_webhooks_deliveries{instance=\"acme\",status=\"failed\"} 0.0",
                    "medusa_backup_age_seconds{instance=\"acme\"} -1.0",
                    "medusa_logins_failed_total{instance=\"acme\",reason=\"wrong-password\"} 1.0",
                    "http_server_requests_seconds_bucket",
                    "hikaricp_connections_active",
                    "jvm_memory_used_bytes");
            assertThat(metrics).contains("uri=\"/api/v1/platform/modules\"");

            // The System health page: no backup yet is AMBER.
            JsonNode page = json(get(app, HEALTH, admin));
            assertThat(page.get("status").asString()).isEqualTo("AMBER");
            assertThat(card(page, "database").get("status").asString()).isEqualTo("GREEN");
            assertThat(card(page, "database").get("detail").asString()).startsWith("PostgreSQL 18");
            assertThat(card(page, "modules").get("summary").asString()).endsWith("off");
            assertThat(card(page, "events").get("status").asString()).isEqualTo("GREEN");
            assertThat(card(page, "webhooks").get("summary").asString()).isEqualTo("None set up");
            assertThat(card(page, "disk").get("status").asString()).isNotEqualTo("RED");
            assertThat(card(page, "backup").get("summary").asString()).isEqualTo("No backup recorded");

            jdbc.sql("insert into backup_runs (file_name, size_bytes, host) values ('medusa-1.dump', 2048000, 'test')")
                    .update();
            page = json(get(app, HEALTH, admin));
            assertThat(card(page, "backup").get("status").asString()).isEqualTo("GREEN");
            assertThat(card(page, "backup").get("summary").asString()).isEqualTo("Last one 0 min ago");
            assertThat(card(page, "backup").get("detail").asString()).isEqualTo("medusa-1.dump, 2.0 MB");
            assertThat(management(app, "/actuator/prometheus").body())
                    .doesNotContain("medusa_backup_age_seconds{instance=\"acme\"} -1.0");

            jdbc.sql("update backup_runs set finished_at = now() - interval '3 days'").update();
            assertThat(card(json(get(app, HEALTH, admin)), "backup").get("status").asString()).isEqualTo("AMBER");
            jdbc.sql("update backup_runs set finished_at = now() - interval '8 days'").update();
            page = json(get(app, HEALTH, admin));
            assertThat(card(page, "backup").get("status").asString()).isEqualTo("RED");
            assertThat(page.get("status").asString()).isEqualTo("RED");
            assertThat(card(page, "backup").get("summary").asString()).isEqualTo("Last one 8 days ago");

            // A stuck event of this organization makes Events AMBER.
            UUID organization = jdbc.sql("""
                    select o.organization_id from users u join user_organizations o on o.user_id = u.id
                    where u.username = 'admin'""").query(UUID.class).single();
            UUID event = UUID.randomUUID();
            jdbc.sql("insert into outbox_events values (:id, :organization, 'test.thing.done', '{}', now())")
                    .param("id", event).param("organization", organization).update();
            jdbc.sql("""
                    insert into event_deliveries (id, event_id, receiver, status, attempts, next_attempt_at, last_error)
                    values (gen_random_uuid(), :event, 'test:receiver', 'STUCK', 8, now(), 'It broke')""")
                    .param("event", event).update();
            JsonNode events = card(json(get(app, HEALTH, admin)), "events");
            assertThat(events.get("status").asString()).isEqualTo("AMBER");
            assertThat(events.get("summary").asString()).isEqualTo("1 stuck delivery");
            assertThat(events.get("link").asString()).isEqualTo("/admin/events");
            assertThat(management(app, "/actuator/prometheus").body())
                    .contains("medusa_events_deliveries{instance=\"acme\",status=\"stuck\"} 1.0");

            // Only with the permission.
            assertThat(call(app, "POST", "/api/v1/platform/users", admin,
                    Map.of("username", "sam", "email", "sam@example.com", "password", PASSWORD)).statusCode())
                    .isEqualTo(201);
            assertProblem(get(app, HEALTH, token(app, "sam")), 403, "ACCESS_DENIED");
        }
    }

    private static JsonNode card(JsonNode page, String key) {
        return page.get("cards").valueStream().filter(card -> card.get("key").asString().equals(key))
                .findFirst().orElseThrow();
    }

    private static HttpResponse<String> management(ConfigurableApplicationContext app, String path) throws Exception {
        String port = app.getEnvironment().getRequiredProperty("local.management.port");
        HttpResponse<String> response = HTTP.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .GET().build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return response;
    }
}
