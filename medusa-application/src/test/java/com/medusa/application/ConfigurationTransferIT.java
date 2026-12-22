package com.medusa.application;

import static com.medusa.application.TestApi.PASSWORD;
import static com.medusa.application.TestApi.assertProblem;
import static com.medusa.application.TestApi.call;
import static com.medusa.application.TestApi.get;
import static com.medusa.application.TestApi.json;
import static com.medusa.application.TestApi.request;
import static com.medusa.application.TestApi.send;
import static com.medusa.application.TestApi.token;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;

/**
 * Configuration exported from one installation imports into another, with a preview, and a
 * package that is changed or partly blocked changes nothing (decision 34).
 */
@Testcontainers(disabledWithoutDocker = true)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ConfigurationTransferIT {

    private static final String TRANSFER = "/api/v1/platform/configuration-transfer";
    private static final String FIELDS = "/api/v1/platform/custom-fields";

    @Container
    static final PostgreSQLContainer SOURCE_DB = TestInstance.postgres();
    @Container
    static final PostgreSQLContainer TARGET_DB = TestInstance.postgres();

    private static ConfigurableApplicationContext source;
    private static ConfigurableApplicationContext target;
    private static String sourceAdmin;
    private static String targetAdmin;

    @BeforeAll
    static void start() throws Exception {
        source = TestInstance.startDevelopment(SOURCE_DB, "acme-dev");
        target = TestInstance.startDevelopment(TARGET_DB, "acme-test");
        sourceAdmin = token(source);
        targetAdmin = token(target);
        for (String module : List.of("medusa-warehouse", "medusa-inventory")) {
            for (var app : List.of(source, target)) {
                assertThat(call(app, "POST", "/api/v1/platform/modules/" + module + "/activate", token(app), null)
                        .statusCode()).isIn(200, 409);
            }
        }
    }

    @AfterAll
    static void stop() {
        for (var app : new ConfigurableApplicationContext[] {source, target}) {
            if (app != null) {
                app.close();
            }
        }
    }

    @Test
    @Order(1)
    void configurationMovesToAnotherInstallationAndBlockedPackagesChangeNothing() throws Exception {
        // In the source installation: settings, two fields (one also with a draft), a shared and a personal view.
        configure(source, sourceAdmin, "PLATFORM", "sample.records.pageSize", "5");
        configure(source, sourceAdmin, "ORGANIZATION", "sample.records.pageSize", "7");
        publishField(source, sourceAdmin, "colour", Map.of("label", "Colour", "type", "CHOICE", "listColumn", true,
                "options", List.of(Map.of("value", "red", "label", "Red"), Map.of("value", "blue", "label", "Blue"))));
        String weight = publishField(source, sourceAdmin, "weight", Map.of("label", "Weight", "type", "DECIMAL",
                "minimum", 0.5, "decimalPlaces", 2));
        ok(call(source, "PUT", FIELDS + "/" + weight + "/draft", sourceAdmin,
                Map.of("label", "Draft only", "type", "TEXT", "maxLength", 50)), 200);
        String category = UUID.randomUUID().toString();
        ok(call(source, "POST", "/api/v1/platform/saved-views", sourceAdmin, view("Red tools", true,
                Map.of("category", category, "sort", "name", "columns", List.of("code", "custom:colour")))), 201);
        ok(call(source, "POST", "/api/v1/platform/saved-views", sourceAdmin, view("Only mine", false, Map.of())), 201);

        HttpResponse<String> export = get(source, TRANSFER + "/export", sourceAdmin);
        assertThat(export.statusCode()).as(export.body()).isEqualTo(200);
        assertThat(export.headers().firstValue("Content-Disposition").orElseThrow())
                .startsWith("attachment; filename=\"medusa-configuration-acme-dev-");
        String file = export.body();
        // No database IDs, drafts, personal views, users or secrets travel.
        assertThat(file).doesNotContain(category, "Draft only", "Only mine", "password", "admin@");
        assertThat(json(export).get("signature").asString()).startsWith("hmac-sha256:");
        assertThat(source.getBean(JdbcClient.class)
                .sql("select count(*) from audit_events where action = 'platform.configuration.exported'")
                .query(Integer.class).single()).isEqualTo(1);

        // The preview changes nothing.
        JsonNode preview = ok(post(target, "/preview", targetAdmin, file), 200);
        assertThat(preview.get("sourceInstance").asString()).isEqualTo("acme-dev");
        assertThat(preview.get("applicable").asBoolean()).isTrue();
        assertThat(preview.get("applied").asBoolean()).isFalse();
        assertThat(actions(preview)).containsExactly(
                "SETTING medusa-sample · sample.records.pageSize CREATE",
                "SETTING medusa-sample · sample.records.pageSize (your organization) CREATE",
                "CUSTOM_FIELD Product · Colour CREATE",
                "CUSTOM_FIELD Product · Weight CREATE",
                "SAVED_VIEW inventory.products · Red tools CREATE");
        assertThat(preview.get("items").get(4).get("detail").asString()).contains("Left out", "category");
        assertThat(json(get(target, FIELDS + "?entity=inventory.product", targetAdmin))).isEmpty();

        JsonNode imported = ok(post(target, "/import", targetAdmin, file), 200);
        assertThat(imported.get("applied").asBoolean()).isTrue();
        JsonNode published = json(get(target, FIELDS + "/published?entity=inventory.product", targetAdmin));
        assertThat(published.valueStream().map(field -> field.get("key").asString())).containsExactly("colour", "weight");
        assertThat(published.get(1).get("minimum").decimalValue()).isEqualByComparingTo("0.5");
        JsonNode settings = json(get(target, "/api/v1/platform/configurations/medusa-sample", targetAdmin));
        assertThat(settings.toString()).contains("\"platformValue\":\"5\"", "\"organizationValue\":\"7\"");
        JsonNode views = json(get(target, "/api/v1/platform/saved-views?list=inventory.products", targetAdmin));
        assertThat(views).hasSize(1);
        assertThat(views.get(0).get("shared").asBoolean()).isTrue();
        assertThat(views.get(0).get("settings").toString())
                .isEqualTo("{\"sort\":\"name\",\"columns\":[\"code\",\"custom:colour\"]}");
        JdbcClient targetJdbc = target.getBean(JdbcClient.class);
        assertThat(targetJdbc.sql("select count(*) from audit_events where action = 'platform.configuration.imported'")
                .query(Integer.class).single()).isEqualTo(1);

        // Importing the same package again changes nothing.
        JsonNode again = ok(post(target, "/import", targetAdmin, file), 200);
        assertThat(again.get("items").valueStream().map(item -> item.get("action").asString()).distinct())
                .containsExactly("UNCHANGED");

        // A changed package is refused as a whole.
        assertProblem(post(target, "/preview", targetAdmin, file.replace("\"Colour\"", "\"Color\"")), 422,
                "PACKAGE_NOT_TRUSTED");
        assertProblem(post(target, "/import", targetAdmin, "{\"content\":{},\"signature\":\"x\"}"), 422,
                "PACKAGE_NOT_TRUSTED");
        assertProblem(post(target, "/preview", targetAdmin, "not json"), 422, "INVALID_PACKAGE");

        // A field with a draft here blocks the import, and nothing else in it is applied.
        configure(source, sourceAdmin, "PLATFORM", "sample.records.pageSize", "9");
        publishField(source, sourceAdmin, "size", Map.of("label", "Size", "type", "TEXT", "maxLength", 50));
        String colour = json(get(target, FIELDS + "?entity=inventory.product", targetAdmin)).get(0).get("id").asString();
        ok(call(target, "PUT", FIELDS + "/" + colour + "/draft", targetAdmin, Map.of("label", "Hue", "type", "TEXT", "maxLength", 50)),
                200);
        String second = get(source, TRANSFER + "/export", sourceAdmin).body();
        HttpResponse<String> blocked = post(target, "/import", targetAdmin, second);
        assertThat(blocked.statusCode()).as(blocked.body()).isEqualTo(422);
        JsonNode plan = json(blocked);
        assertThat(plan.get("applicable").asBoolean()).isFalse();
        assertThat(plan.get("applied").asBoolean()).isFalse();
        assertThat(actions(plan)).contains("SETTING medusa-sample · sample.records.pageSize UPDATE",
                "CUSTOM_FIELD Product · Colour BLOCKED", "CUSTOM_FIELD Product · Size CREATE");
        assertThat(json(get(target, FIELDS + "/published?entity=inventory.product", targetAdmin))).hasSize(2);
        assertThat(json(get(target, "/api/v1/platform/configurations/medusa-sample", targetAdmin)).toString())
                .contains("\"platformValue\":\"5\"");
        // Leaves the target without the draft for the next test.
        assertThat(call(target, "DELETE", FIELDS + "/" + colour + "/draft", targetAdmin, null).statusCode())
                .isIn(200, 204);
    }

    @Test
    @Order(2)
    void exportAndImportNeedTheirPermissions() throws Exception {
        String name = "user-" + UUID.randomUUID().toString().substring(0, 8);
        String id = ok(call(target, "POST", "/api/v1/platform/users", targetAdmin,
                Map.of("username", name, "email", name + "@example.com", "password", PASSWORD)), 201)
                .get("id").asString();
        List<Object> roles = new ArrayList<>(List.of(
                TestInstance.createRole(target, name + "-import", "platform.configuration.import")));
        ok(call(target, "PUT", "/api/v1/platform/users/" + id + "/roles", targetAdmin, Map.of("roleIds", roles)), 200);
        String importer = token(target, name);
        assertProblem(get(target, TRANSFER + "/export", importer), 403, "ACCESS_DENIED");

        // May preview, but applying a package with fields also needs the right to manage fields.
        publishField(source, sourceAdmin, "grade", Map.of("label", "Grade", "type", "TEXT", "maxLength", 50));
        String file = get(source, TRANSFER + "/export", sourceAdmin).body();
        assertThat(actions(ok(post(target, "/preview", importer, file), 200)))
                .contains("CUSTOM_FIELD Product · Grade CREATE");
        assertProblem(post(target, "/import", importer, file), 403, "ACCESS_DENIED");
        assertThat(json(get(target, FIELDS + "/published?entity=inventory.product", targetAdmin))).hasSize(2);
    }

    private static HttpResponse<String> post(ConfigurableApplicationContext app, String path, String token,
            String file) throws Exception {
        return send(request(app, TRANSFER + path)
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(file)));
    }

    private static List<String> actions(JsonNode plan) {
        return plan.get("items").valueStream().map(item -> item.get("kind").asString() + " "
                + item.get("name").asString() + " " + item.get("action").asString()).toList();
    }

    private static void configure(ConfigurableApplicationContext app, String token, String scope, String key,
            String value) throws Exception {
        ok(call(app, "PUT", "/api/v1/platform/configurations/medusa-sample", token,
                Map.of("scope", scope, "values", new HashMap<>(Map.of(key, value)))), 200);
    }

    private static String publishField(ConfigurableApplicationContext app, String token, String key,
            Map<String, Object> definition) throws Exception {
        String id = ok(call(app, "POST", FIELDS, token,
                Map.of("entity", "inventory.product", "key", key, "definition", definition)), 201).get("id").asString();
        ok(call(app, "POST", FIELDS + "/" + id + "/publish", token, null), 200);
        return id;
    }

    private static Map<String, Object> view(String name, boolean shared, Map<String, Object> settings) {
        return Map.of("list", "inventory.products", "view", Map.of("name", name, "shared", shared, "settings", settings));
    }

    private static JsonNode ok(HttpResponse<String> response, int status) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        return json(response);
    }
}
