package com.medusa.application;

import static com.medusa.application.TestApi.PASSWORD;
import static com.medusa.application.TestApi.assertProblem;
import static com.medusa.application.TestApi.call;
import static com.medusa.application.TestApi.get;
import static com.medusa.application.TestApi.json;
import static com.medusa.application.TestApi.token;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.medusa.contracts.events.EventOutbox;
import com.medusa.core.events.service.EventDispatcher;
import com.medusa.testmodules.TestModules.CatalogWithReceiver;
import com.medusa.testmodules.TestModules.CatalogWithReceiver.Thing;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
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
 * Proves that events are delivered once after their transaction commits, retried after failures,
 * also after the application stopped, and marked stuck at last (decision 58). Skipped when Docker is not available.
 */
@Testcontainers(disabledWithoutDocker = true)
class EventOutboxIT {

    private static final String DELIVERIES = "/api/v1/platform/events/deliveries";

    @Container
    static final PostgreSQLContainer POSTGRES = TestInstance.postgres();

    @BeforeAll
    static void quickRetries() {
        // Only the test moves deliveries on, and failed ones are due again at once.
        System.setProperty("medusa.events.poll", "PT1H");
        System.setProperty("medusa.events.first-retry", "PT0S");
        System.setProperty("medusa.events.attempts", "3");
    }

    @AfterAll
    static void normalRetries() {
        System.clearProperty("medusa.events.poll");
        System.clearProperty("medusa.events.first-retry");
        System.clearProperty("medusa.events.attempts");
    }

    @BeforeEach
    void reset() {
        CatalogWithReceiver.FAILURES.set(0);
        CatalogWithReceiver.RECEIVED.clear();
    }

    @Test
    void deliversOnceAfterCommitRetriesAndMarksStuckDeliveries() throws Exception {
        try (ConfigurableApplicationContext app = TestInstance.startDevelopment(POSTGRES, "acme",
                CatalogWithReceiver.class)) {
            String admin = token(app);
            UUID organization = organization(app);

            // While the receiver's module is off, its events are skipped.
            UUID skipped = publish(app, organization, "off");
            assertThat(delivery(app, skipped)).isEqualTo("SKIPPED 0 Its module was off");
            assertThat(call(app, "POST", "/api/v1/platform/modules/test-catalog/activate", admin, null)
                    .statusCode()).isEqualTo(200);

            // Delivered right after the commit, once.
            UUID first = publish(app, organization, "first");
            assertThat(CatalogWithReceiver.RECEIVED).containsExactly(first);
            assertThat(delivery(app, first)).isEqualTo("DELIVERED 1 null");
            assertThat(received(app, "first")).containsExactly("attempt 1");

            // A rolled-back transaction leaves no event; publishing needs a transaction.

            assertThatThrownBy(() -> transaction(app).executeWithoutResult(status -> {
                app.getBean(EventOutbox.class).publish(organization, CatalogWithReceiver.TYPE, new Thing("lost"));
                throw new IllegalStateException("The work failed");
            })).hasMessage("The work failed");
            assertThat(events(app, "lost")).isZero();
            assertThatThrownBy(() -> app.getBean(EventOutbox.class)
                    .publish(organization, CatalogWithReceiver.TYPE, new Thing("loose")))
                    .isInstanceOf(IllegalStateException.class);

            // Two failures, then success: the receiver's database work happens once.
            CatalogWithReceiver.FAILURES.set(2);
            UUID retried = publish(app, organization, "retried");
            assertThat(delivery(app, retried)).isEqualTo("PENDING 1 The receiver is down");
            app.getBean(EventDispatcher.class).deliverDue();
            app.getBean(EventDispatcher.class).deliverDue();
            assertThat(delivery(app, retried)).isEqualTo("DELIVERED 3 null");
            assertThat(CatalogWithReceiver.RECEIVED).containsExactly(first, retried);
            assertThat(received(app, "retried")).containsExactly("attempt 3");

            // After three failures it is stuck until someone delivers it again.
            CatalogWithReceiver.FAILURES.set(5);
            UUID stuck = publish(app, organization, "stuck");
            app.getBean(EventDispatcher.class).deliverDue();
            app.getBean(EventDispatcher.class).deliverDue();
            app.getBean(EventDispatcher.class).deliverDue();
            assertThat(delivery(app, stuck)).isEqualTo("STUCK 3 The receiver is down");
            JsonNode listed = json(get(app, DELIVERIES + "?status=STUCK", admin));
            assertThat(listed.size()).isEqualTo(1);
            assertThat(listed.get(0).get("eventId").asString()).isEqualTo(stuck.toString());
            assertThat(listed.get(0).get("receiver").asString()).isEqualTo("test-catalog:count-things");
            assertThat(listed.get(0).get("lastError").asString()).isEqualTo("The receiver is down");
            String deliveryId = listed.get(0).get("id").asString();

            CatalogWithReceiver.FAILURES.set(0);
            assertThat(call(app, "POST", DELIVERIES + "/" + deliveryId + "/retry", admin, null).statusCode())
                    .isEqualTo(204);
            assertThat(delivery(app, stuck)).isEqualTo("DELIVERED 1 null");
            assertProblem(call(app, "POST", DELIVERIES + "/" + deliveryId + "/retry", admin, null), 409,
                    "DELIVERY_NOT_STUCK");
            assertProblem(call(app, "POST", DELIVERIES + "/" + UUID.randomUUID() + "/retry", admin, null), 404,
                    "DELIVERY_NOT_FOUND");
            assertThat(json(get(app, DELIVERIES + "?status=STUCK", admin)).size()).isZero();
            assertProblem(get(app, DELIVERIES + "?status=LOST", admin), 400, "UNKNOWN_STATUS");

            assertThat(call(app, "POST", "/api/v1/platform/users", admin,
                    Map.of("username", "sam", "email", "sam@example.com", "password", PASSWORD)).statusCode())
                    .isEqualTo(201);
            String sam = token(app, "sam");
            assertProblem(get(app, DELIVERIES, sam), 403, "ACCESS_DENIED");
            assertProblem(call(app, "POST", DELIVERIES + "/" + deliveryId + "/retry", sam, null), 403,
                    "ACCESS_DENIED");
        }
    }

    @Test
    void aDeliveryLeftOpenWhenTheApplicationStopsIsMadeOnceAfterItStartsAgain() throws Exception {
        UUID waiting;
        try (ConfigurableApplicationContext app = TestInstance.startDevelopment(POSTGRES, "acme",
                CatalogWithReceiver.class)) {
            call(app, "POST", "/api/v1/platform/modules/test-catalog/activate", token(app), null);
            CatalogWithReceiver.FAILURES.set(1);
            waiting = publish(app, organization(app), "across-a-stop");
            assertThat(delivery(app, waiting)).isEqualTo("PENDING 1 The receiver is down");
        }

        try (ConfigurableApplicationContext app = TestInstance.startDevelopment(POSTGRES, "acme",
                CatalogWithReceiver.class)) {
            app.getBean(EventDispatcher.class).deliverDue();
            app.getBean(EventDispatcher.class).deliverDue();
            assertThat(delivery(app, waiting)).isEqualTo("DELIVERED 2 null");
            assertThat(CatalogWithReceiver.RECEIVED).containsExactly(waiting);
            assertThat(received(app, "across-a-stop")).containsExactly("attempt 2");
            // Both tests share the database; the other one starts with the module off.
            assertThat(call(app, "POST", "/api/v1/platform/modules/test-catalog/deactivate", token(app), null)
                    .statusCode()).isEqualTo(200);
        }
    }

    private static UUID publish(ConfigurableApplicationContext app, UUID organization, String name) {
        transaction(app).executeWithoutResult(status ->
                app.getBean(EventOutbox.class).publish(organization, CatalogWithReceiver.TYPE, new Thing(name)));
        return app.getBean(JdbcClient.class).sql("select id from outbox_events where payload ->> 'name' = :name")
                .param("name", name).query(UUID.class).single();
    }

    private static TransactionTemplate transaction(ConfigurableApplicationContext app) {
        return new TransactionTemplate(app.getBean(PlatformTransactionManager.class));
    }

    private static int events(ConfigurableApplicationContext app, String name) {
        return app.getBean(JdbcClient.class).sql("select count(*) from outbox_events where payload ->> 'name' = :name")
                .param("name", name).query(Integer.class).single();
    }

    private static UUID organization(ConfigurableApplicationContext app) {
        return app.getBean(JdbcClient.class).sql("select id from organizations order by created_at limit 1")
                .query(UUID.class).single();
    }

    private static String delivery(ConfigurableApplicationContext app, UUID eventId) {
        return app.getBean(JdbcClient.class)
                .sql("select status || ' ' || attempts || ' ' || coalesce(last_error, 'null')"
                        + " from event_deliveries where event_id = :event")
                .param("event", eventId).query(String.class).single();
    }

    private static java.util.List<String> received(ConfigurableApplicationContext app, String name) {
        return app.getBean(JdbcClient.class)
                .sql("select detail from audit_events where action = 'test.thing.received' and target = :target")
                .param("target", "thing:" + name).query(String.class).list();
    }
}
