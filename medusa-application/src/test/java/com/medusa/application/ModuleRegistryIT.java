package com.medusa.application;

import static com.medusa.application.TestApi.PASSWORD;
import static com.medusa.application.TestApi.assertProblem;
import static com.medusa.application.TestApi.call;
import static com.medusa.application.TestApi.get;
import static com.medusa.application.TestApi.json;
import static com.medusa.application.TestApi.token;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.medusa.contracts.module.PlatformContract;
import com.medusa.testmodules.TestModules;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;

/**
 * Proves that modules are found, registered and managed without any change to core. Each test gets
 * a fresh database. Skipped when Docker is not available.
 */
@Testcontainers(disabledWithoutDocker = true)
class ModuleRegistryIT {

    private static final String MODULES = "/api/v1/platform/modules";

    @Container
    final PostgreSQLContainer postgres = TestInstance.postgres();

    @Test
    void installedModulesAreRegisteredOnceAndStartInactive() throws Exception {
        for (int start = 1; start <= 2; start++) {
            try (ConfigurableApplicationContext app = start(TestModules.All.class)) {
                String admin = token(app);
                JsonNode modules = json(get(app, MODULES, admin));

                assertThat(modules.valueStream().map(module -> module.get("id").asString()))
                        .containsExactly("medusa-inventory", "medusa-planning", "medusa-procurement", "medusa-quality", "medusa-reports", "medusa-rules",
                                "medusa-sales", "medusa-sample", "medusa-supplier", "medusa-warehouse", "medusa-workflow", "test-catalog", "test-incomplete",
                                "test-orders");
                assertThat(modules.valueStream().map(ModuleRegistryIT::state))
                        .containsOnly("REGISTERED INACTIVE");
                assertThat(modules.get(13).get("dependencies").get(0).asString()).isEqualTo("test-catalog");
                assertThat(json(get(app, "/api/v1/auth/me", admin)).get("permissions").toString())
                        .contains("catalog.item.read");
                assertThat(events(app)).containsExactly(
                        "module.registered medusa-inventory",
                        "module.registered medusa-planning",
                        "module.registered medusa-procurement",
                        "module.registered medusa-quality",
                        "module.registered medusa-reports",
                        "module.registered medusa-rules",
                        "module.registered medusa-sales",
                        "module.registered medusa-sample",
                        "module.registered medusa-supplier",
                        "module.registered medusa-warehouse",
                        "module.registered medusa-workflow",
                        "module.registered test-catalog",
                        "module.registered test-incomplete",
                        "module.registered test-orders");
            }
        }
    }

    @Test
    void dependenciesDecideTheOrderOfActivationAndDeactivation() throws Exception {
        try (ConfigurableApplicationContext app = start(TestModules.All.class)) {
            String admin = token(app);

            assertProblem(change(app, admin, "test-orders", "activate"), 409, "MODULE_DEPENDENCIES_INACTIVE");
            assertThat(state(json(change(app, admin, "test-catalog", "activate")))).isEqualTo("REGISTERED ACTIVE");
            assertThat(change(app, admin, "test-orders", "activate").statusCode()).isEqualTo(200);
            assertThat(change(app, admin, "test-orders", "activate").statusCode()).isEqualTo(200);

            JsonNode orders = json(get(app, MODULES + "/test-orders", admin));
            assertThat(orders.get("contractVersion").asString()).isEqualTo(PlatformContract.VERSION);
            assertThat(orders.get("needs").toString()).contains("\"moduleId\":\"test-catalog\"",
                    "\"minimumVersion\":\"1.0.0\"", "\"version\":\"1.0.0\"", "\"fits\":true");
            JsonNode catalog = json(get(app, MODULES + "/test-catalog", admin));
            assertThat(catalog.get("neededBy").toString()).contains("\"moduleId\":\"test-orders\"", "\"active\":true");
            assertThat(catalog.get("module").get("neededBy").toString()).isEqualTo("[\"test-orders\"]");
            assertThat(catalog.get("permissions").toString()).contains("catalog.item.read", "View catalog items");
            JsonNode incomplete = json(get(app, MODULES + "/test-incomplete", admin));
            assertThat(incomplete.get("needs").toString()).contains("\"installed\":false", "\"fits\":false");
            assertProblem(get(app, MODULES + "/test-absent", admin), 404, "MODULE_NOT_FOUND");

            HttpResponse<String> blocked = change(app, admin, "test-catalog", "deactivate");
            assertProblem(blocked, 409, "MODULE_HAS_ACTIVE_DEPENDENTS");
            assertThat(json(blocked).get("detail").asString()).contains("test-orders");
            assertThat(change(app, admin, "test-orders", "deactivate").statusCode()).isEqualTo(200);
            assertThat(change(app, admin, "test-catalog", "deactivate").statusCode()).isEqualTo(200);

            assertProblem(change(app, admin, "test-incomplete", "activate"), 409, "MODULE_DEPENDENCIES_INACTIVE");
            assertProblem(change(app, admin, "test-absent", "activate"), 404, "MODULE_NOT_FOUND");
            assertThat(events(app)).filteredOn(event -> !event.startsWith("module.registered")).containsExactly(
                    "module.activated test-catalog",
                    "module.activated test-orders",
                    "module.deactivated test-orders",
                    "module.deactivated test-catalog");
        }
    }

    @Test
    void activationSurvivesARestartUntilAModuleIsRemoved() throws Exception {
        try (ConfigurableApplicationContext app = start(TestModules.All.class)) {
            change(app, token(app), "test-catalog", "activate");
            change(app, token(app), "test-orders", "activate");
        }
        try (ConfigurableApplicationContext app = start(TestModules.All.class)) {
            assertThat(states(app)).containsEntry("test-catalog", "REGISTERED ACTIVE")
                    .containsEntry("test-orders", "REGISTERED ACTIVE");
        }
        try (ConfigurableApplicationContext app = start(TestModules.OrdersWithoutCatalog.class)) {
            assertThat(states(app)).containsEntry("test-catalog", "MISSING INACTIVE")
                    .containsEntry("test-orders", "REGISTERED INACTIVE");
            assertThat(json(get(app, MODULES, token(app))).get(13).get("version").asString()).isEqualTo("2.0.0");
            assertProblem(change(app, token(app), "test-catalog", "activate"), 409, "MODULE_NOT_INSTALLED");
            assertThat(events(app)).endsWith(
                    "module.deactivated test-catalog", "module.deactivated test-orders");
        }
        try (ConfigurableApplicationContext app = start(TestModules.All.class)) {
            assertThat(states(app)).containsEntry("test-catalog", "REGISTERED INACTIVE");
            assertThat(change(app, token(app), "test-catalog", "activate").statusCode()).isEqualTo(200);
        }
    }

    @Test
    void aDependencyInAVersionThatDoesNotFitStopsStartup() {
        assertThatThrownBy(() -> start(TestModules.OrdersNeedingNewerCatalog.class).close())
                .hasStackTraceContaining("Module test-orders needs test-catalog 1.1.0 or a later 1.x version,"
                        + " but test-catalog 1.0.0 is installed.");
    }

    @Test
    void usersWithoutPermissionCannotSeeOrChangeModules() throws Exception {
        try (ConfigurableApplicationContext app = start(TestModules.Catalog.class)) {
            assertThat(call(app, "POST", "/api/v1/platform/users", token(app),
                    Map.of("username", "sam", "email", "sam@example.com", "password", PASSWORD)).statusCode())
                    .isEqualTo(201);
            String sam = token(app, "sam");

            assertProblem(get(app, MODULES, sam), 403, "ACCESS_DENIED");
            assertProblem(get(app, MODULES + "/test-catalog", sam), 403, "ACCESS_DENIED");
            assertProblem(change(app, sam, "test-catalog", "activate"), 403, "ACCESS_DENIED");
            assertProblem(change(app, sam, "test-catalog", "deactivate"), 403, "ACCESS_DENIED");
        }
    }

    private ConfigurableApplicationContext start(Class<?> modules) {
        return TestInstance.startDevelopment(postgres, "acme", modules);
    }

    private static HttpResponse<String> change(
            ConfigurableApplicationContext app, String token, String moduleId, String operation) throws Exception {
        return call(app, "POST", MODULES + "/" + moduleId + "/" + operation, token, null);
    }

    private static Map<String, String> states(ConfigurableApplicationContext app) throws Exception {
        return json(get(app, MODULES, token(app))).valueStream()
                .collect(Collectors.toMap(
                        module -> module.get("id").asString(), ModuleRegistryIT::state));
    }

    private static String state(JsonNode module) {
        return module.get("registrationStatus").asString() + " " + module.get("activationStatus").asString();
    }

    private static List<String> events(ConfigurableApplicationContext app) {
        return app.getBean(JdbcClient.class).sql("""
                select action || ' ' || replace(target, 'module:', '') from audit_events
                where action like 'module.%' order by created_at, id""").query(String.class).list();
    }
}
