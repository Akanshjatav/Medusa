package com.medusa.application;

import static com.medusa.application.TestApi.PASSWORD;
import static com.medusa.application.TestApi.assertProblem;
import static com.medusa.application.TestApi.call;
import static com.medusa.application.TestApi.get;
import static com.medusa.application.TestApi.json;
import static com.medusa.application.TestApi.request;
import static com.medusa.application.TestApi.send;
import static com.medusa.application.TestApi.token;
import static com.medusa.application.TestInstance.createRole;
import static com.medusa.testmodules.ConfigurableModule.ENABLED;
import static com.medusa.testmodules.ConfigurableModule.PAGE_SIZE;
import static com.medusa.testmodules.ConfigurableModule.WAREHOUSE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.medusa.contracts.module.ConfigurationReader;
import com.medusa.testmodules.ConfigurableModule;
import java.net.http.HttpResponse;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;

/** Skipped when Docker is not available. */
@Testcontainers(disabledWithoutDocker = true)
class ConfigurationIT {

    private static final String SETTINGS = "/api/v1/platform/configurations/" + ConfigurableModule.ID;

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18.7");

    private static ConfigurableApplicationContext app;
    private static ConfigurationReader reader;
    private static JdbcClient jdbc;
    private static String admin;
    private static UUID organization;

    @BeforeAll
    static void start() throws Exception {
        app = TestInstance.startDevelopment(POSTGRES, "acme", ConfigurableModule.class);
        reader = app.getBean(ConfigurationReader.class);
        jdbc = app.getBean(JdbcClient.class);
        admin = token(app);
        organization = UUID.fromString(json(get(app, "/api/v1/auth/me", admin))
                .get("organization").get("id").asString());
    }

    @AfterAll
    static void stop() {
        if (app != null) {
            app.close();
        }
    }

    @BeforeEach
    void removeStoredValues() {
        jdbc.sql("delete from module_configurations").update();
        jdbc.sql("delete from audit_events where action = 'configuration.changed'").update();
    }

    @Test
    void organizationValueReplacesInstanceValueWhichReplacesDefault() throws Exception {
        assertThat(setting(PAGE_SIZE).get("effectiveValue").asString()).isEqualTo("20");
        assertThat(reader.getLong(PAGE_SIZE, organization)).isEqualTo(20);

        assertThat(update("PLATFORM", PAGE_SIZE, "30").statusCode()).isEqualTo(200);
        assertThat(update("ORGANIZATION", PAGE_SIZE, "40").statusCode()).isEqualTo(200);
        JsonNode setting = setting(PAGE_SIZE);
        assertThat(setting.get("platformValue").asString()).isEqualTo("30");
        assertThat(setting.get("organizationValue").asString()).isEqualTo("40");
        assertThat(setting.get("effectiveValue").asString()).isEqualTo("40");
        assertThat(reader.getLong(PAGE_SIZE, organization)).isEqualTo(40);
        assertThat(reader.getLong(PAGE_SIZE, UUID.randomUUID())).as("another organization").isEqualTo(30);
        assertThat(reader.getLong(PAGE_SIZE, null)).isEqualTo(30);

        assertThat(update("ORGANIZATION", PAGE_SIZE, null).statusCode()).isEqualTo(200);
        assertThat(reader.getLong(PAGE_SIZE, organization)).isEqualTo(30);
        assertThat(update("PLATFORM", PAGE_SIZE, null).statusCode()).isEqualTo(200);
        assertThat(reader.getLong(PAGE_SIZE, organization)).isEqualTo(20);
    }

    @Test
    void invalidChangesAreRejectedAndNothingIsStored() throws Exception {
        assertProblem(update("PLATFORM", "configurable.unknown", "1"), 400, "UNKNOWN_CONFIGURATION");
        assertProblem(update("PLATFORM", PAGE_SIZE, "many"), 400, "INVALID_CONFIGURATION");
        assertProblem(update("PLATFORM", PAGE_SIZE, "101"), 400, "INVALID_CONFIGURATION");
        assertProblem(update("PLATFORM", ENABLED, "yes"), 400, "INVALID_CONFIGURATION");
        assertProblem(update("PLATFORM", WAREHOUSE, "a name that is too long"), 400, "INVALID_CONFIGURATION");
        assertProblem(update("PLATFORM", WAREHOUSE, "a\0b"), 400, "INVALID_CONFIGURATION");
        assertProblem(update("PLATFORM", WAREHOUSE, null), 400, "INVALID_CONFIGURATION");
        assertProblem(update("ORGANIZATION", ENABLED, "false"), 400, "CONFIGURATION_SCOPE_NOT_ALLOWED");
        assertProblem(update("EVERYWHERE", ENABLED, "false"), 400, "BAD_REQUEST");
        assertProblem(call(app, "PUT", SETTINGS, admin, Map.of("scope", "PLATFORM", "values", Map.of())),
                400, "VALIDATION_FAILED");
        assertProblem(call(app, "PUT", SETTINGS, admin,
                Map.of("scope", "PLATFORM", "values", Map.of(ENABLED, "false", PAGE_SIZE, "0"))),
                400, "INVALID_CONFIGURATION");
        assertProblem(get(app, "/api/v1/platform/configurations/test-absent", admin), 404, "MODULE_NOT_FOUND");

        assertThat(jdbc.sql("select count(*) from module_configurations").query(Integer.class).single()).isZero();
        assertThat(auditDetails()).isEmpty();
    }

    @Test
    void changesAreAuditedWithoutTheirValues() throws Exception {
        update("PLATFORM", WAREHOUSE, "Berlin");
        update("PLATFORM", WAREHOUSE, "Berlin");

        assertThat(auditDetails()).containsExactly("PLATFORM [" + WAREHOUSE + "]");
    }

    @Test
    void moduleNeedsItsRequiredSettingsBeforeActivation() throws Exception {
        String activate = "/api/v1/platform/modules/" + ConfigurableModule.ID + "/activate";
        assertThatThrownBy(() -> reader.getString(WAREHOUSE, organization))
                .isInstanceOf(IllegalStateException.class);
        assertProblem(call(app, "POST", activate, admin, null), 409, "MODULE_CONFIGURATION_MISSING");

        update("PLATFORM", WAREHOUSE, "Berlin");

        assertThat(call(app, "POST", activate, admin, null).statusCode()).isEqualTo(200);
        assertThat(reader.getString(WAREHOUSE, organization)).isEqualTo("Berlin");
        assertProblem(update("PLATFORM", WAREHOUSE, null), 400, "INVALID_CONFIGURATION");
    }

    @Test
    void storedValueThatIsNoLongerValidIsIgnored() throws Exception {
        update("PLATFORM", PAGE_SIZE, "30");
        jdbc.sql("update module_configurations set value = '500'").update();

        assertThat(reader.getLong(PAGE_SIZE, organization)).isEqualTo(20);
        assertThat(setting(PAGE_SIZE).get("platformValue").asString()).isEqualTo("500");
    }

    @Test
    void readingAndChangingNeedSeparatePermissions() throws Exception {
        String reader = createUser("reader", "platform.configuration.read");
        String outsider = createUser("outsider", "platform.user.read");

        assertThat(get(app, SETTINGS, reader).statusCode()).isEqualTo(200);
        assertProblem(call(app, "PUT", SETTINGS, reader,
                Map.of("scope", "PLATFORM", "values", Map.of(PAGE_SIZE, "30"))), 403, "ACCESS_DENIED");
        assertProblem(get(app, SETTINGS, outsider), 403, "ACCESS_DENIED");
        assertProblem(send(request(app, SETTINGS).GET()), 401, "UNAUTHENTICATED");
    }

    private static HttpResponse<String> update(String scope, String key, String value) throws Exception {
        Map<String, String> values = new HashMap<>();
        values.put(key, value);
        return call(app, "PUT", SETTINGS, admin, Map.of("scope", scope, "values", values));
    }

    private static JsonNode setting(String key) throws Exception {
        return json(get(app, SETTINGS, admin)).get("settings").valueStream()
                .filter(setting -> setting.get("key").asString().equals(key))
                .findFirst().orElseThrow();
    }

    private static List<String> auditDetails() {
        return jdbc.sql("select detail from audit_events where action = 'configuration.changed'")
                .query(String.class).list();
    }

    private static String createUser(String username, String permission) throws Exception {
        String id = json(call(app, "POST", "/api/v1/platform/users", admin,
                Map.of("username", username, "email", username + "@example.com", "password", PASSWORD)))
                .get("id").asString();
        assertThat(call(app, "PUT", "/api/v1/platform/users/" + id + "/roles", admin,
                Map.of("roleIds", List.of(createRole(app, username, permission)))).statusCode()).isEqualTo(200);
        return token(app, username);
    }
}
