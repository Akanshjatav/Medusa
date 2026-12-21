package com.medusa.application;

import static com.medusa.application.TestApi.PASSWORD;
import static com.medusa.application.TestApi.assertProblem;
import static com.medusa.application.TestApi.call;
import static com.medusa.application.TestApi.get;
import static com.medusa.application.TestApi.json;
import static com.medusa.application.TestApi.send;
import static com.medusa.application.TestApi.token;
import static com.medusa.application.TestInstance.createRole;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.http.HttpResponse;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;

/** The Inventory product catalog, and how it uses Warehouse only through its published lookup. */
@Testcontainers(disabledWithoutDocker = true)
class InventoryModuleIT {

    private static final String UNITS = "/api/v1/inventory/units";
    private static final String CATEGORIES = "/api/v1/inventory/categories";
    private static final String PRODUCTS = "/api/v1/inventory/products";
    private static final String WAREHOUSES = "/api/v1/warehouse/warehouses";
    private static final String INVENTORY_MODULE = "/api/v1/platform/modules/medusa-inventory";
    private static final String WAREHOUSE_MODULE = "/api/v1/platform/modules/medusa-warehouse";

    @Container
    static final PostgreSQLContainer POSTGRES = TestInstance.postgres();

    private static ConfigurableApplicationContext app;
    private static JdbcClient jdbc;
    private static String admin;

    @BeforeAll
    static void start() throws Exception {
        app = TestInstance.startDevelopment(POSTGRES, "acme");
        jdbc = app.getBean(JdbcClient.class);
        admin = token(app);
    }

    @AfterAll
    static void stop() {
        if (app != null) {
            app.close();
        }
    }

    @BeforeEach
    void activateWithoutData() throws Exception {
        for (String table : List.of("inventory_product_units", "inventory_products", "inventory_categories",
                "inventory_units", "warehouse_warehouses", "audit_events")) {
            jdbc.sql("delete from " + table).update();
        }
        assertThat(call(app, "POST", WAREHOUSE_MODULE + "/activate", admin, null).statusCode()).isEqualTo(200);
        assertThat(call(app, "POST", INVENTORY_MODULE + "/activate", admin, null).statusCode()).isEqualTo(200);
    }

    @Test
    void unitsAreCreatedWithFixedCodeAndDecimalPlaces() throws Exception {
        HttpResponse<String> response = call(app, "POST", UNITS, admin,
                Map.of("code", " kg ", "name", " Kilogram ", "decimalPlaces", 3));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        JsonNode created = json(response);
        String id = created.get("id").asString();
        assertThat(created.get("code").asString()).isEqualTo("KG");
        assertThat(created.get("name").asString()).isEqualTo("Kilogram");
        assertThat(created.get("decimalPlaces").asInt()).isEqualTo(3);
        assertThat(json(get(app, UNITS + "/" + id, admin))).isEqualTo(created);

        JsonNode updated = json(call(app, "PUT", UNITS + "/" + id, admin,
                Map.of("name", "Kilo", "code", "G", "decimalPlaces", 0)));
        assertThat(updated.get("name").asString()).isEqualTo("Kilo");
        assertThat(updated.get("code").asString()).isEqualTo("KG");
        assertThat(updated.get("decimalPlaces").asInt()).isEqualTo(3);

        assertProblem(call(app, "POST", UNITS, admin, Map.of("code", "Kg", "name", "Again", "decimalPlaces", 0)),
                409, "CONFLICT");
        for (Object places : List.of(-1, 5, "x")) {
            assertProblem(call(app, "POST", UNITS, admin, Map.of("code", "N", "name", "N", "decimalPlaces", places)),
                    400, places instanceof String ? "BAD_REQUEST" : "VALIDATION_FAILED");
        }
        assertProblem(call(app, "POST", UNITS, admin, Map.of("code", "N", "name", "N")), 400, "VALIDATION_FAILED");

        unit("PCS", "Piece", 0);
        assertThat(codes(json(get(app, UNITS, admin)))).containsExactly("KG", "PCS");
        assertThat(codes(json(get(app, UNITS + "?search=piec", admin)))).containsExactly("PCS");
        assertThat(codes(json(get(app, UNITS + "?sort=decimalPlaces&direction=desc", admin))))
                .containsExactly("KG", "PCS");
        assertThat(audit()).containsExactly("inventory.unit.created inventory-unit:" + id,
                "inventory.unit.updated inventory-unit:" + id, "inventory.unit.created inventory-unit:"
                        + json(get(app, UNITS + "?search=pcs", admin)).get("items").get(0).get("id").asString());
    }

    @Test
    void categoriesAreCreatedUpdatedAndListed() throws Exception {
        String id = category("tools", "Tools");
        category("PAINT", "Paint");
        JsonNode updated = json(call(app, "PUT", CATEGORIES + "/" + id, admin,
                Map.of("name", "Hand tools", "description", " Hammers ")));
        assertThat(updated.get("code").asString()).isEqualTo("TOOLS");
        assertThat(updated.get("name").asString()).isEqualTo("Hand tools");
        assertThat(updated.get("description").asString()).isEqualTo("Hammers");
        assertProblem(call(app, "POST", CATEGORIES, admin, Map.of("code", "Tools", "name", "Again")), 409, "CONFLICT");
        assertThat(codes(json(get(app, CATEGORIES + "?sort=name", admin)))).containsExactly("TOOLS", "PAINT");
        assertThat(codes(json(get(app, CATEGORIES + "?search=hand", admin)))).containsExactly("TOOLS");
        assertProblem(get(app, CATEGORIES + "/" + UUID.randomUUID(), admin), 404, "NOT_FOUND");
    }

    @Test
    void productsHaveABaseUnitOtherUnitsACategoryAndADefaultWarehouse() throws Exception {
        String pcs = unit("PCS", "Piece", 0);
        String box = unit("BOX", "Box", 2);
        String category = category("TOOLS", "Tools");
        String warehouse = warehouse("MAIN");

        Map<String, Object> request = new HashMap<>(Map.of("code", " ham-01 ", "name", " Hammer ",
                "baseUnitId", pcs, "categoryId", category, "defaultWarehouseId", warehouse,
                "units", List.of(Map.of("unitId", box, "factor", 12))));
        HttpResponse<String> response = call(app, "POST", PRODUCTS, admin, request);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        JsonNode created = json(response);
        String id = created.get("id").asString();
        assertThat(created.get("code").asString()).isEqualTo("HAM-01");
        assertThat(created.get("name").asString()).isEqualTo("Hammer");
        assertThat(created.get("active").asBoolean()).isTrue();
        assertThat(created.get("baseUnit").get("code").asString()).isEqualTo("PCS");
        assertThat(created.get("category").get("code").asString()).isEqualTo("TOOLS");
        assertThat(created.get("defaultWarehouse").get("code").asString()).isEqualTo("MAIN");
        assertThat(created.get("defaultWarehouse").get("active").asBoolean()).isTrue();
        assertThat(created.get("units").get(0).get("unit").get("code").asString()).isEqualTo("BOX");
        assertThat(created.get("units").get(0).get("factor").decimalValue()).isEqualByComparingTo("12");
        assertThat(json(get(app, PRODUCTS + "/" + id, admin))).isEqualTo(created);

        JsonNode updated = json(call(app, "PUT", PRODUCTS + "/" + id, admin, Map.of("name", "Claw hammer",
                "baseUnitId", box, "code", "OTHER", "units", List.of(Map.of("unitId", box, "factor", "6.0")))));
        assertThat(updated.get("code").asString()).isEqualTo("HAM-01");
        assertThat(updated.get("baseUnit").get("code").asString()).isEqualTo("PCS");
        assertThat(updated.get("name").asString()).isEqualTo("Claw hammer");
        assertThat(updated.get("category").isNull()).isTrue();
        assertThat(updated.get("defaultWarehouse").isNull()).isTrue();
        assertThat(updated.get("units").get(0).get("factor").decimalValue()).isEqualByComparingTo("6");
        assertThat(json(get(app, PRODUCTS + "/" + id, admin))).isEqualTo(updated);

        assertThat(json(call(app, "PUT", PRODUCTS + "/" + id, admin, Map.of("name", "Claw hammer")))
                .get("units").size()).isZero();
        assertProblem(call(app, "POST", PRODUCTS, admin, Map.of("code", "ham-01", "name", "Again", "baseUnitId", pcs)),
                409, "CONFLICT");
        assertThat(audit()).containsSubsequence("inventory.product.created inventory-product:" + id,
                "inventory.product.updated inventory-product:" + id, "inventory.product.updated inventory-product:" + id);
    }

    @Test
    void otherUnitsFollowTheBaseUnit() throws Exception {
        String pcs = unit("PCS", "Piece", 0);
        String box = unit("BOX", "Box", 0);
        String kg = unit("KG", "Kilogram", 3);
        String gram = unit("G", "Gram", 0);

        assertUnusable(product("A", pcs, List.of(Map.of("unitId", box, "factor", "0.5"))), "finer than PCS");
        assertUnusable(product("A", pcs, List.of(Map.of("unitId", pcs, "factor", 1))), "base unit");
        assertUnusable(product("A", pcs, List.of(Map.of("unitId", box, "factor", 12), Map.of("unitId", box, "factor", 6))),
                "only once");
        assertUnusable(product("A", pcs, List.of(Map.of("unitId", UUID.randomUUID(), "factor", 1))), "does not exist");
        assertUnusable(product("A", UUID.randomUUID().toString(), List.of()), "base unit does not exist");
        for (Object factor : List.of(0, -2, "0.00001", "1E16")) {
            assertProblem(product("A", pcs, List.of(Map.of("unitId", box, "factor", factor))), 400, "VALIDATION_FAILED");
        }

        HttpResponse<String> grams = product("FLOUR", kg, List.of(Map.of("unitId", gram, "factor", "0.001")));
        assertThat(grams.statusCode()).as(grams.body()).isEqualTo(201);
        assertThat(json(grams).get("units").get(0).get("factor").decimalValue()).isEqualByComparingTo("0.001");
        assertThat(jdbc.sql("select count(*) from inventory_products").query(Integer.class).single()).isOne();
    }

    @Test
    void theDefaultWarehouseMustBeAnActiveWarehouseOfTheOrganization() throws Exception {
        String pcs = unit("PCS", "Piece", 0);
        String closed = warehouse("CLOSED");
        call(app, "POST", WAREHOUSES + "/" + closed + "/deactivate", admin, null);
        UUID other = otherOrganization();
        String foreign = json(call(app, "POST", WAREHOUSES,
                createUser("stranger", other, "warehouse.warehouse.manage"), Map.of("code", "THEIRS", "name", "Theirs")))
                .get("id").asString();

        assertUnusable(withWarehouse(pcs, closed), "is inactive");
        assertUnusable(withWarehouse(pcs, foreign), "does not exist");
        assertUnusable(withWarehouse(pcs, UUID.randomUUID().toString()), "does not exist");

        String main = warehouse("MAIN");
        String id = json(withWarehouse(pcs, main)).get("id").asString();
        call(app, "POST", WAREHOUSES + "/" + main + "/deactivate", admin, null);
        JsonNode kept = json(call(app, "PUT", PRODUCTS + "/" + id, admin,
                Map.of("name", "Renamed", "defaultWarehouseId", main)));
        assertThat(kept.get("defaultWarehouse").get("active").asBoolean()).isFalse();
        assertUnusable(call(app, "PUT", PRODUCTS + "/" + id, admin,
                Map.of("name", "Renamed", "defaultWarehouseId", closed)), "is inactive");
    }

    @Test
    void productsAreFilteredSearchedSortedAndActivatedOnce() throws Exception {
        String pcs = unit("PCS", "Piece", 0);
        String tools = category("TOOLS", "Tools");
        String saw = json(call(app, "POST", PRODUCTS, admin,
                Map.of("code", "SAW", "name", "Saw 100%", "baseUnitId", pcs, "categoryId", tools))).get("id").asString();
        product("BOLT_1", pcs, List.of());
        product("ANVIL", pcs, List.of());

        for (int time = 0; time < 2; time++) {
            assertThat(json(call(app, "POST", PRODUCTS + "/" + saw + "/deactivate", admin, null))
                    .get("active").asBoolean()).isFalse();
        }
        JsonNode all = json(get(app, PRODUCTS, admin));
        assertThat(codes(all)).containsExactly("ANVIL", "BOLT_1", "SAW");
        assertThat(all.get("items").get(2).get("category").get("code").asString()).isEqualTo("TOOLS");
        assertThat(all.get("items").get(0).get("category").isNull()).isTrue();
        assertThat(all.get("items").get(0).get("baseUnit").get("code").asString()).isEqualTo("PCS");
        assertThat(codes(json(get(app, PRODUCTS + "?active=true", admin)))).containsExactly("ANVIL", "BOLT_1");
        assertThat(codes(json(get(app, PRODUCTS + "?categoryId=" + tools, admin)))).containsExactly("SAW");
        assertThat(codes(json(get(app, PRODUCTS + "?search=_", admin)))).containsExactly("BOLT_1");
        assertThat(codes(json(get(app, PRODUCTS + "?search=%25", admin)))).containsExactly("SAW");
        assertThat(codes(json(get(app, PRODUCTS + "?sort=code&direction=desc&size=2", admin))))
                .containsExactly("SAW", "BOLT_1");
        assertProblem(get(app, PRODUCTS + "?sort=organizationId", admin), 400, "BAD_REQUEST");

        assertThat(json(call(app, "POST", PRODUCTS + "/" + saw + "/activate", admin, null))
                .get("active").asBoolean()).isTrue();
        assertThat(audit()).containsSubsequence("inventory.product.deactivated inventory-product:" + saw,
                "inventory.product.activated inventory-product:" + saw);
        assertThat(audit()).filteredOn(entry -> entry.startsWith("inventory.product.deactivated")).hasSize(1);
    }

    @Test
    void readingAndManagingNeedSeparatePermissions() throws Exception {
        String reader = createUser("reader", null, "inventory.catalog.read");
        String outsider = createUser("outsider", null, "warehouse.warehouse.read");
        String pcs = unit("PCS", "Piece", 0);
        String id = json(product("A", pcs, List.of())).get("id").asString();

        for (String path : List.of(UNITS, CATEGORIES, PRODUCTS, PRODUCTS + "/" + id, UNITS + "/" + pcs)) {
            assertThat(get(app, path, reader).statusCode()).isEqualTo(200);
            assertProblem(get(app, path, outsider), 403, "ACCESS_DENIED");
        }
        assertProblem(call(app, "POST", UNITS, reader, Map.of("code", "X", "name", "X", "decimalPlaces", 0)),
                403, "ACCESS_DENIED");
        assertProblem(call(app, "POST", CATEGORIES, reader, Map.of("code", "X", "name", "X")), 403, "ACCESS_DENIED");
        assertProblem(call(app, "PUT", PRODUCTS + "/" + id, reader, Map.of("name", "X")), 403, "ACCESS_DENIED");
        assertProblem(call(app, "POST", PRODUCTS + "/" + id + "/deactivate", reader, null), 403, "ACCESS_DENIED");
        assertThat(navigation(reader)).containsExactly("inventory.products", "inventory.categories", "inventory.units");
        assertThat(navigation(outsider)).doesNotContain("inventory.products");
        assertProblem(send(TestApi.request(app, PRODUCTS).GET()), 401, "UNAUTHENTICATED");
    }

    @Test
    void organizationsCannotSeeOrUseEachOthersCatalog() throws Exception {
        String pcs = unit("PCS", "Piece", 0);
        String tools = category("TOOLS", "Tools");
        String id = json(product("A", pcs, List.of())).get("id").asString();
        UUID other = otherOrganization();
        String stranger = createUser("stranger", other, "inventory.catalog.read", "inventory.catalog.manage");

        for (String path : List.of(UNITS, CATEGORIES, PRODUCTS)) {
            assertThat(json(get(app, path, stranger)).get("totalItems").asInt()).isZero();
        }
        assertProblem(get(app, PRODUCTS + "/" + id, stranger), 404, "NOT_FOUND");
        assertProblem(get(app, UNITS + "/" + pcs, stranger), 404, "NOT_FOUND");
        assertProblem(call(app, "PUT", PRODUCTS + "/" + id, stranger, Map.of("name", "Taken")), 404, "NOT_FOUND");
        assertProblem(call(app, "PUT", CATEGORIES + "/" + tools, stranger, Map.of("name", "Taken")), 404, "NOT_FOUND");
        assertProblem(call(app, "POST", PRODUCTS + "/" + id + "/deactivate", stranger, null), 404, "NOT_FOUND");
        assertUnusable(call(app, "POST", PRODUCTS, stranger, Map.of("code", "A", "name", "A", "baseUnitId", pcs)),
                "base unit does not exist");

        String theirUnit = json(call(app, "POST", UNITS, stranger, Map.of("code", "PCS", "name", "Piece", "decimalPlaces", 0)))
                .get("id").asString();
        assertUnusable(call(app, "POST", PRODUCTS, stranger, Map.of("code", "A", "name", "A", "baseUnitId", theirUnit,
                "categoryId", tools)), "category does not exist");
        assertThat(call(app, "POST", PRODUCTS, stranger, Map.of("code", "A", "name", "A", "baseUnitId", theirUnit))
                .statusCode()).isEqualTo(201);
        assertThat(codes(json(get(app, PRODUCTS, admin)))).containsExactly("A");
        assertThat(jdbc.sql("select count(*) from inventory_products").query(Integer.class).single()).isEqualTo(2);
    }

    @Test
    void theDatabaseRefusesAProductWithAnotherOrganizationsUnit() throws Exception {
        String pcs = unit("PCS", "Piece", 0);
        UUID other = otherOrganization();
        UUID user = jdbc.sql("select id from users where username = 'admin'").query(UUID.class).single();
        assertThatThrownBy(() -> jdbc.sql("""
                insert into inventory_products (id, organization_id, code, name, base_unit_id, active,
                    created_at, updated_at, created_by)
                values (:id, :organization, 'X', 'X', :unit, true, now(), now(), :user)""")
                .param("id", UUID.randomUUID()).param("organization", other).param("unit", UUID.fromString(pcs))
                .param("user", user).update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void inventoryNeedsAnActiveWarehouseModule() throws Exception {
        String pcs = unit("PCS", "Piece", 0);
        assertProblem(call(app, "POST", WAREHOUSE_MODULE + "/deactivate", admin, null), 409, "MODULE_HAS_ACTIVE_DEPENDENTS");
        assertThat(call(app, "POST", INVENTORY_MODULE + "/deactivate", admin, null).statusCode()).isEqualTo(200);
        assertProblem(get(app, PRODUCTS, admin), 403, "MODULE_INACTIVE");
        assertProblem(get(app, UNITS + "/" + pcs, admin), 403, "MODULE_INACTIVE");
        assertProblem(call(app, "POST", CATEGORIES, admin, Map.of("code", "X", "name", "X")), 403, "MODULE_INACTIVE");
        assertThat(navigation(admin)).doesNotContain("inventory.products");

        assertThat(call(app, "POST", WAREHOUSE_MODULE + "/deactivate", admin, null).statusCode()).isEqualTo(200);
        assertProblem(call(app, "POST", INVENTORY_MODULE + "/activate", admin, null), 409, "MODULE_DEPENDENCIES_INACTIVE");
        assertThat(call(app, "POST", WAREHOUSE_MODULE + "/activate", admin, null).statusCode()).isEqualTo(200);
        assertThat(call(app, "POST", INVENTORY_MODULE + "/activate", admin, null).statusCode()).isEqualTo(200);
        assertThat(codes(json(get(app, UNITS, admin)))).containsExactly("PCS");
    }

    private static void assertUnusable(HttpResponse<String> response, String detail) {
        assertProblem(response, 422, "UNPROCESSABLE_CONTENT");
        assertThat(json(response).get("detail").asString()).contains(detail);
    }

    private static HttpResponse<String> product(String code, String baseUnit, List<Map<String, Object>> units)
            throws Exception {
        return call(app, "POST", PRODUCTS, admin,
                Map.of("code", code, "name", "Product " + code, "baseUnitId", baseUnit, "units", units));
    }

    private static HttpResponse<String> withWarehouse(String baseUnit, String warehouse) throws Exception {
        return call(app, "POST", PRODUCTS, admin, Map.of("code", "P-" + UUID.randomUUID().toString().substring(0, 8),
                "name", "P", "baseUnitId", baseUnit, "defaultWarehouseId", warehouse));
    }

    private static String unit(String code, String name, int decimalPlaces) throws Exception {
        return created(call(app, "POST", UNITS, admin,
                Map.of("code", code, "name", name, "decimalPlaces", decimalPlaces)));
    }

    private static String category(String code, String name) throws Exception {
        return created(call(app, "POST", CATEGORIES, admin, Map.of("code", code, "name", name)));
    }

    private static String warehouse(String code) throws Exception {
        return created(call(app, "POST", WAREHOUSES, admin, Map.of("code", code, "name", "Warehouse " + code)));
    }

    private static String created(HttpResponse<String> response) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        return json(response).get("id").asString();
    }

    private static List<String> codes(JsonNode page) {
        return page.get("items").valueStream().map(item -> item.get("code").asString()).toList();
    }

    private static List<String> audit() {
        return jdbc.sql("select action || ' ' || target from audit_events where action like 'inventory.%' order by created_at, id")
                .query(String.class).list();
    }

    private static List<String> navigation(String token) throws Exception {
        return json(get(app, "/api/v1/platform/navigation", token)).valueStream()
                .map(entry -> entry.get("routeKey").asString()).toList();
    }

    private static UUID otherOrganization() {
        UUID other = UUID.randomUUID();
        jdbc.sql("insert into organizations values (:id, :code, 'Other', true, now(), now())")
                .param("id", other).param("code", "other-" + other.toString().substring(0, 8)).update();
        return other;
    }

    /** @param organizationId null for the administrator's organization */
    private static String createUser(String username, UUID organizationId, String... permissions) throws Exception {
        String name = username + "-" + UUID.randomUUID().toString().substring(0, 8);
        String id = json(call(app, "POST", "/api/v1/platform/users", admin,
                Map.of("username", name, "email", name + "@example.com", "password", PASSWORD)))
                .get("id").asString();
        assertThat(call(app, "PUT", "/api/v1/platform/users/" + id + "/roles", admin,
                Map.of("roleIds", Arrays.stream(permissions).map(key -> createRole(app, name + "-" + key, key)).toList()))
                .statusCode()).isEqualTo(200);
        if (organizationId != null) {
            jdbc.sql("update user_organizations set organization_id = :organization where user_id = :user")
                    .param("organization", organizationId).param("user", UUID.fromString(id)).update();
        }
        return token(app, name);
    }
}
