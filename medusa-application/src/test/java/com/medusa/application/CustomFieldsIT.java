package com.medusa.application;

import static com.medusa.application.TestApi.PASSWORD;
import static com.medusa.application.TestApi.assertProblem;
import static com.medusa.application.TestApi.call;
import static com.medusa.application.TestApi.get;
import static com.medusa.application.TestApi.json;
import static com.medusa.application.TestApi.token;
import static com.medusa.application.TestInstance.createRole;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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

/** Custom product fields: definitions, versions, checked values and permissions (decision 32). */
@Testcontainers(disabledWithoutDocker = true)
class CustomFieldsIT {

    private static final String FIELDS = "/api/v1/platform/custom-fields";
    private static final String PRODUCTS = "/api/v1/inventory/products";
    private static final String PRODUCT = "inventory.product";

    @Container
    static final PostgreSQLContainer POSTGRES = TestInstance.postgres();

    private static ConfigurableApplicationContext app;
    private static JdbcClient jdbc;
    private static String admin;

    private String pcs;

    @BeforeAll
    static void start() throws Exception {
        app = TestInstance.startDevelopment(POSTGRES, "acme");
        jdbc = app.getBean(JdbcClient.class);
        admin = token(app);
        for (String module : List.of("medusa-warehouse", "medusa-inventory")) {
            assertThat(call(app, "POST", "/api/v1/platform/modules/" + module + "/activate", admin, null)
                    .statusCode()).isEqualTo(200);
        }
    }

    @AfterAll
    static void stop() {
        if (app != null) {
            app.close();
        }
    }

    @BeforeEach
    void clean() throws Exception {
        jdbc.sql("""
                truncate custom_fields, inventory_stock_commands, inventory_stock_movements, inventory_stock_balances, inventory_stock_reservations, inventory_stock_hold_changes, inventory_stock_holds,
                    inventory_stock_document_lines, inventory_stock_documents, inventory_product_units,
                    inventory_products, inventory_categories, inventory_units, audit_events cascade""").update();
        pcs = id(ok(call(app, "POST", "/api/v1/inventory/units", admin,
                Map.of("code", "PCS", "name", "Piece", "decimalPlaces", 0)), 201));
    }

    @Test
    void aPublishedFieldIsCheckedAndShownOnProducts() throws Exception {
        JsonNode entities = json(get(app, FIELDS + "/entities", admin));
        assertThat(entities.get(0).get("key").asString()).isEqualTo(PRODUCT);
        assertThat(entities.get(0).get("moduleId").asString()).isEqualTo("medusa-inventory");
        assertThat(entities.get(0).get("systemFields").toString()).contains("\"code\"", "\"onHand\"");

        String colour = id(create("colour", choice("Colour", true, "red", "blue")));
        assertThat(json(get(app, FIELDS + "/published?entity=" + PRODUCT, admin)).size()).isZero();
        // A draft is not a field of products yet.
        assertThat(call(app, "POST", PRODUCTS, admin, product("HAM", Map.of("colour", "red"))).body())
                .contains("colour is not a custom field of Product.");

        ok(call(app, "POST", FIELDS + "/" + colour + "/publish", admin, null), 200);
        String warranty = id(create("warrantyMonths", Map.of("label", "Warranty months", "type", "INTEGER",
                "required", true, "minimum", 0, "maximum", 120, "position", 2)));
        ok(call(app, "POST", FIELDS + "/" + warranty + "/publish", admin, null), 200);
        String price = id(create("listPrice", Map.of("label", "List price", "type", "DECIMAL", "decimalPlaces", 4,
                "position", 3)));
        ok(call(app, "POST", FIELDS + "/" + price + "/publish", admin, null), 200);
        JsonNode published = json(get(app, FIELDS + "/published?entity=" + PRODUCT, admin));
        assertThat(published.valueStream().map(field -> field.get("key").asString()))
                .containsExactly("colour", "warrantyMonths", "listPrice");

        HttpResponse<String> refused = call(app, "POST", PRODUCTS, admin,
                product("HAM", Map.of("colour", "green", "listPrice", "1.23456")));
        assertProblem(refused, 422, "UNPROCESSABLE_CONTENT");
        assertThat(json(refused).get("detail").asString()).contains("Colour must be one of its options.",
                "Warranty months is required.", "List price must have at most 4 decimal places.");
        assertThat(count("inventory_products")).isZero();

        HttpResponse<String> created = call(app, "POST", PRODUCTS, admin, product("HAM",
                Map.of("colour", "blue", "warrantyMonths", 24, "listPrice", "12345678901.1234")));
        JsonNode hammer = ok(created, 201);
        // Exactly as stored: in field order, and the decimal never passes through a double.
        assertThat(created.body())
                .contains("\"customAttributes\":{\"colour\":\"blue\",\"warrantyMonths\":24,\"listPrice\":12345678901.1234}");
        JsonNode listed = json(get(app, PRODUCTS, admin)).get("items").get(0);
        assertThat(listed.get("customAttributes").get("listPrice").decimalValue()).isEqualByComparingTo("12345678901.1234");

        // Without customAttributes a change leaves the values; with them, every published field is replaced.
        String path = PRODUCTS + "/" + id(hammer);
        assertThat(ok(call(app, "PUT", path, admin, Map.of("name", "Claw hammer")), 200).get("customAttributes")
                .get("colour").asString()).isEqualTo("blue");
        assertThat(call(app, "PUT", path, admin, Map.of("name", "Hammer", "customAttributes", Map.of("colour", "red")))
                .body()).contains("Warranty months is required.");
        assertThat(ok(call(app, "PUT", path, admin, Map.of("name", "Hammer",
                "customAttributes", Map.of("colour", "red", "warrantyMonths", "36"))), 200).get("customAttributes")
                .toString()).isEqualTo("{\"colour\":\"red\",\"warrantyMonths\":36}");
    }

    @Test
    void systemControlledFieldsCannotBeDefinedOrSet() throws Exception {
        for (String key : List.of("code", "onHand", "OnHand", "baseUnitId", "customAttributes")) {
            HttpResponse<String> response = call(app, "POST", FIELDS, admin,
                    Map.of("entity", PRODUCT, "key", key, "definition", text("X", 10)));
            assertThat(response.statusCode()).as(key + ": " + response.body()).isIn(422);
        }
        assertProblem(call(app, "POST", FIELDS, admin, Map.of("entity", PRODUCT, "key", "onHand",
                "definition", text("X", 10))), 422, "SYSTEM_FIELD");
        assertProblem(call(app, "POST", FIELDS, admin, Map.of("entity", "inventory.stock", "key", "x",
                "definition", text("X", 10))), 422, "UNKNOWN_ENTITY");

        String hammer = id(ok(call(app, "POST", PRODUCTS, admin, product("HAM", Map.of())), 201));
        HttpResponse<String> refused = call(app, "PUT", PRODUCTS + "/" + hammer, admin, Map.of("name", "Hammer",
                "customAttributes", Map.of("code", "OTHER", "onHand", 1000)));
        assertProblem(refused, 422, "UNPROCESSABLE_CONTENT");
        assertThat(json(refused).get("detail").asString())
                .contains("code is controlled by the system", "onHand is controlled by the system");
        JsonNode unchanged = json(get(app, PRODUCTS + "/" + hammer, admin));
        assertThat(unchanged.get("code").asString()).isEqualTo("HAM");
        assertThat(unchanged.get("customAttributes").size()).isZero();
        assertThat(jdbc.sql("select custom_attributes::text from inventory_products").query(String.class).single())
                .isEqualTo("{}");
    }

    @Test
    void draftsPublishingRestoringAndRetiringKeepEveryVersion() throws Exception {
        String field = id(create("material", text("Material", 30)));
        ok(call(app, "POST", FIELDS + "/" + field + "/publish", admin, null), 200);
        String hammer = id(ok(call(app, "POST", PRODUCTS, admin, product("HAM", Map.of("material", "Steel"))), 201));

        // A new draft changes nothing on products until it is published.
        JsonNode drafted = ok(call(app, "PUT", FIELDS + "/" + field + "/draft", admin, text("Main material", 40)), 200);
        assertThat(drafted.get("draft").get("version").asInt()).isEqualTo(2);
        assertThat(json(get(app, FIELDS + "/published?entity=" + PRODUCT, admin)).get(0).get("label").asString())
                .isEqualTo("Material");
        assertProblem(call(app, "POST", FIELDS + "/" + field + "/versions/1/restore", admin, null), 409, "DRAFT_PENDING");
        JsonNode v2 = ok(call(app, "POST", FIELDS + "/" + field + "/publish", admin, null), 200);
        assertThat(v2.get("published").get("definition").get("label").asString()).isEqualTo("Main material");
        assertThat(v2.get("versions").valueStream().map(v -> v.get("status").asString()))
                .containsExactly("PUBLISHED", "SUPERSEDED");
        assertProblem(call(app, "POST", FIELDS + "/" + field + "/publish", admin, null), 409, "NO_DRAFT");

        JsonNode restored = ok(call(app, "POST", FIELDS + "/" + field + "/versions/1/restore", admin, null), 200);
        assertThat(restored.get("published").get("version").asInt()).isEqualTo(3);
        assertThat(restored.get("published").get("definition").get("label").asString()).isEqualTo("Material");
        assertProblem(call(app, "POST", FIELDS + "/" + field + "/versions/3/restore", admin, null), 409,
                "VERSION_IS_CURRENT");

        // Retiring hides the value and keeps it; restoring brings it back.
        assertThat(ok(call(app, "POST", FIELDS + "/" + field + "/retire", admin, null), 200).get("status").asString())
                .isEqualTo("RETIRED");
        assertThat(json(get(app, PRODUCTS + "/" + hammer, admin)).get("customAttributes").size()).isZero();
        ok(call(app, "PUT", PRODUCTS + "/" + hammer, admin, Map.of("name", "Hammer", "customAttributes", Map.of())), 200);
        assertProblem(call(app, "POST", FIELDS + "/" + field + "/retire", admin, null), 409, "NOT_PUBLISHED");
        ok(call(app, "POST", FIELDS + "/" + field + "/versions/2/restore", admin, null), 200);
        assertThat(json(get(app, PRODUCTS + "/" + hammer, admin)).get("customAttributes").get("material").asString())
                .isEqualTo("Steel");

        // A field that was only ever a draft disappears with its draft; a key is never used twice.
        String scrap = id(create("scrap", text("Scrap", 5)));
        assertThat(call(app, "DELETE", FIELDS + "/" + scrap + "/draft", admin, null).statusCode()).isEqualTo(204);
        assertProblem(get(app, FIELDS + "/" + scrap, admin), 404, "NOT_FOUND");
        assertProblem(call(app, "POST", FIELDS, admin, Map.of("entity", PRODUCT, "key", "material",
                "definition", text("Again", 5))), 409, "CUSTOM_FIELD_EXISTS");

        assertThatThrownBy(() -> jdbc.sql("update custom_field_versions set label = 'Changed' where version = 1").update())
                .hasMessageContaining("changes only from draft to published");
        assertThatThrownBy(() -> jdbc.sql("delete from custom_field_versions where status <> 'DRAFT'").update())
                .hasMessageContaining("cannot be deleted");
        assertThat(jdbc.sql("select action from audit_events where action like 'platform.custom-field.%' order by created_at")
                .query(String.class).list()).containsExactly("platform.custom-field.created",
                "platform.custom-field.published", "platform.custom-field.draft-saved",
                "platform.custom-field.published", "platform.custom-field.restored", "platform.custom-field.retired",
                "platform.custom-field.restored", "platform.custom-field.created",
                "platform.custom-field.draft-discarded");
    }

    @Test
    void aVersionThatExistingValuesDoNotFitIsRefused() throws Exception {
        String material = id(create("material", text("Material", 30)));
        ok(call(app, "POST", FIELDS + "/" + material + "/publish", admin, null), 200);
        String colour = id(create("colour", choice("Colour", false, "red", "blue")));
        ok(call(app, "POST", FIELDS + "/" + colour + "/publish", admin, null), 200);
        ok(call(app, "POST", PRODUCTS, admin, product("HAM", Map.of("material", "Stainless steel", "colour", "blue"))),
                201);
        ok(call(app, "POST", PRODUCTS, admin, product("SAW", Map.of("material", "Oak"))), 201);

        for (Map<String, Object> narrower : List.of(text("Material", 10),
                Map.<String, Object>of("label", "Material", "type", "INTEGER"))) {
            ok(call(app, "PUT", FIELDS + "/" + material + "/draft", admin, narrower), 200);
            HttpResponse<String> refused = call(app, "POST", FIELDS + "/" + material + "/publish", admin, null);
            assertProblem(refused, 409, "CUSTOM_FIELD_INCOMPATIBLE");
            assertThat(json(refused).get("detail").asString()).startsWith(
                    narrower.get("type").equals("INTEGER") ? "2 records have" : "1 record has");
        }
        ok(call(app, "PUT", FIELDS + "/" + material + "/draft", admin, text("Material", 15)), 200);
        ok(call(app, "POST", FIELDS + "/" + material + "/publish", admin, null), 200);

        ok(call(app, "PUT", FIELDS + "/" + colour + "/draft", admin, choice("Colour", false, "red", "green")), 200);
        assertProblem(call(app, "POST", FIELDS + "/" + colour + "/publish", admin, null), 409, "CUSTOM_FIELD_INCOMPATIBLE");
        // Renaming an option is fine: products store its value.
        ok(call(app, "PUT", FIELDS + "/" + colour + "/draft", admin, Map.of("label", "Colour", "type", "CHOICE",
                "options", List.of(Map.of("value", "red", "label", "Red"), Map.of("value", "blue", "label", "Navy")))), 200);
        ok(call(app, "POST", FIELDS + "/" + colour + "/publish", admin, null), 200);

        assertProblem(call(app, "PUT", FIELDS + "/" + colour + "/draft", admin,
                Map.of("label", "Colour", "type", "CHOICE")), 422, "INVALID_CUSTOM_FIELD");
        assertProblem(call(app, "PUT", FIELDS + "/" + colour + "/draft", admin,
                Map.of("label", "Colour", "type", "TEXT", "maxLength", 501)), 422, "INVALID_CUSTOM_FIELD");
    }

    @Test
    void definingNeedsItsOwnPermissionsAndEveryOrganizationSharesTheFields() throws Exception {
        String reader = user(null, "platform.metadata.read");
        String catalog = user(null, "inventory.catalog.read");
        String field = id(create("material", text("Material", 30)));
        assertThat(json(get(app, FIELDS + "?entity=" + PRODUCT, reader)).size()).isEqualTo(1);
        assertProblem(call(app, "POST", FIELDS + "/" + field + "/publish", reader, null), 403, "ACCESS_DENIED");
        assertProblem(call(app, "POST", FIELDS, reader, Map.of("entity", PRODUCT, "key", "x",
                "definition", text("X", 5))), 403, "ACCESS_DENIED");
        assertProblem(get(app, FIELDS + "?entity=" + PRODUCT, catalog), 403, "ACCESS_DENIED");
        ok(call(app, "POST", FIELDS + "/" + field + "/publish", admin, null), 200);
        assertThat(json(get(app, FIELDS + "/published?entity=" + PRODUCT, catalog)).size()).isEqualTo(1);
        assertProblem(get(app, FIELDS + "/published?entity=nothing.here", catalog), 422, "UNKNOWN_ENTITY");

        UUID other = UUID.randomUUID();
        jdbc.sql("insert into organizations values (:id, :code, 'Other', true, now(), now())")
                .param("id", other).param("code", "other-" + other.toString().substring(0, 8)).update();
        String stranger = user(other, "inventory.catalog.read", "inventory.catalog.manage");
        String theirUnit = id(ok(call(app, "POST", "/api/v1/inventory/units", stranger,
                Map.of("code", "PCS", "name", "Piece", "decimalPlaces", 0)), 201));
        Map<String, Object> theirs = new HashMap<>(product("HAM", Map.of("material", "Plastic")));
        theirs.put("baseUnitId", theirUnit);
        ok(call(app, "POST", PRODUCTS, stranger, theirs), 201);
        ok(call(app, "POST", PRODUCTS, admin, product("HAM", Map.of("material", "Steel"))), 201);
        assertThat(json(get(app, PRODUCTS, stranger)).get("items").get(0).get("customAttributes").get("material")
                .asString()).isEqualTo("Plastic");
        assertThat(json(get(app, PRODUCTS, admin)).get("items").size()).isEqualTo(1);
    }

    /** Publishing waits for products being saved, and the other way round. */
    @Test
    void oneDraftPublishedByManyAtOnceIsPublishedOnce() throws Exception {
        String field = id(create("material", text("Material", 30)));
        List<Callable<HttpResponse<String>>> requests = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            requests.add(() -> call(app, "POST", FIELDS + "/" + field + "/publish", admin, null));
        }
        List<Integer> statuses = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(requests.size())) {
            for (Future<HttpResponse<String>> answer : pool.invokeAll(requests)) {
                statuses.add(answer.get().statusCode());
            }
        }
        assertThat(statuses.stream().sorted()).containsExactly(200, 409, 409, 409, 409, 409);
        assertThat(jdbc.sql("select count(*) from custom_field_versions where status = 'PUBLISHED'")
                .query(Integer.class).single()).isEqualTo(1);
    }

    private JsonNode create(String key, Map<String, Object> definition) throws Exception {
        JsonNode created = ok(call(app, "POST", FIELDS, admin,
                Map.of("entity", PRODUCT, "key", key, "definition", definition)), 201);
        assertThat(created.get("status").asString()).isEqualTo("DRAFT");
        return created;
    }

    private static Map<String, Object> text(String label, int maxLength) {
        return Map.of("label", label, "type", "TEXT", "maxLength", maxLength);
    }

    private static Map<String, Object> choice(String label, boolean listColumn, String... values) {
        List<Map<String, String>> options = new ArrayList<>();
        for (String value : values) {
            options.add(Map.of("value", value, "label", value.substring(0, 1).toUpperCase() + value.substring(1)));
        }
        return Map.of("label", label, "type", "CHOICE", "listColumn", listColumn, "options", options, "position", 1);
    }

    private Map<String, Object> product(String code, Map<String, Object> attributes) {
        return Map.of("code", code, "name", code, "baseUnitId", pcs, "customAttributes", attributes);
    }

    private static JsonNode ok(HttpResponse<String> response, int status) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        return json(response);
    }

    private static String id(JsonNode node) {
        return node.get("id").asString();
    }

    private static int count(String table) {
        return jdbc.sql("select count(*) from " + table).query(Integer.class).single();
    }

    private static String user(UUID organizationId, String... permissions) throws Exception {
        String name = "user-" + UUID.randomUUID().toString().substring(0, 8);
        String id = id(ok(call(app, "POST", "/api/v1/platform/users", admin,
                Map.of("username", name, "email", name + "@example.com", "password", PASSWORD)), 201));
        List<Object> roles = new ArrayList<>();
        for (String key : permissions) {
            roles.add(createRole(app, name + "-" + key, key));
        }
        assertThat(call(app, "PUT", "/api/v1/platform/users/" + id + "/roles", admin, Map.of("roleIds", roles))
                .statusCode()).isEqualTo(200);
        if (organizationId != null) {
            jdbc.sql("update user_organizations set organization_id = :organization where user_id = :user")
                    .param("organization", organizationId).param("user", UUID.fromString(id)).update();
        }
        return token(app, name);
    }
}
