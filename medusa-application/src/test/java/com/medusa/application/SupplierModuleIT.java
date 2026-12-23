package com.medusa.application;

import static com.medusa.application.TestApi.assertProblem;
import static com.medusa.application.TestApi.call;
import static com.medusa.application.TestApi.get;
import static com.medusa.application.TestApi.json;
import static com.medusa.application.TestApi.PASSWORD;
import static com.medusa.application.TestApi.token;
import static com.medusa.application.TestInstance.createRole;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.medusa.modules.supplier.api.SupplierLookup;
import com.medusa.modules.supplier.api.SupplierNotUsableException;
import java.net.http.HttpResponse;
import java.util.ArrayList;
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

/** Suppliers, their categories and what they sell (V2 Phase 7, Step 2). */
@Testcontainers(disabledWithoutDocker = true)
class SupplierModuleIT {

    private static final String SUPPLIERS = "/api/v1/supplier/suppliers";
    private static final String CATEGORIES = "/api/v1/supplier/categories";

    @Container
    static final PostgreSQLContainer POSTGRES = TestInstance.postgres();

    private static ConfigurableApplicationContext app;
    private static JdbcClient jdbc;
    private static String admin;
    private static UUID organization;

    private String pcs;
    private String box;
    private String hammer;
    private String saw;

    @BeforeAll
    static void start() throws Exception {
        app = TestInstance.startDevelopment(POSTGRES, "acme");
        jdbc = app.getBean(JdbcClient.class);
        admin = token(app);
        assertProblem(call(app, "POST", "/api/v1/platform/modules/medusa-supplier/activate", admin, null), 409,
                "MODULE_DEPENDENCIES_INACTIVE");
        for (String module : List.of("medusa-warehouse", "medusa-inventory", "medusa-supplier")) {
            assertThat(call(app, "POST", "/api/v1/platform/modules/" + module + "/activate", admin, null)
                    .statusCode()).isEqualTo(200);
        }
        organization = jdbc.sql("""
                select o.organization_id from users u join user_organizations o on o.user_id = u.id
                where u.username = 'admin'""").query(UUID.class).single();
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
                truncate supplier_products, supplier_suppliers, supplier_categories, inventory_stock_commands,
                    inventory_stock_movements, inventory_stock_balances, inventory_stock_reservations, inventory_stock_hold_changes, inventory_stock_holds, inventory_stock_document_lines,
                    inventory_stock_documents, inventory_product_units,
                    inventory_products, inventory_categories, inventory_units, audit_events""").update();
        pcs = id(created("/api/v1/inventory/units", Map.of("code", "PCS", "name", "Piece", "decimalPlaces", 0)));
        box = id(created("/api/v1/inventory/units", Map.of("code", "BOX", "name", "Box", "decimalPlaces", 0)));
        hammer = id(created("/api/v1/inventory/products", Map.of("code", "HAM", "name", "Hammer", "baseUnitId", pcs,
                "units", List.of(Map.of("unitId", box, "factor", 12)))));
        saw = id(created("/api/v1/inventory/products", Map.of("code", "SAW", "name", "Saw", "baseUnitId", pcs)));
    }

    @Test
    void suppliersAreKeptPerOrganizationWithTheirCategory() throws Exception {
        String tools = id(created(CATEGORIES, Map.of("code", "tools", "name", "Tools")));
        assertProblem(call(app, "POST", CATEGORIES, admin, Map.of("code", "TOOLS", "name", "Again")), 409, "CONFLICT");

        Map<String, Object> acme = new HashMap<>(Map.of("code", " acme-1 ", "name", "Acme Tools",
                "categoryId", tools, "email", "Sales@Acme.Example", "paymentTermsDays", 30, "phone", " "));
        JsonNode supplier = json(created(SUPPLIERS, acme));
        assertThat(supplier.get("code").asString()).isEqualTo("ACME-1");
        assertThat(supplier.get("category").get("code").asString()).isEqualTo("TOOLS");
        assertThat(supplier.get("email").asString()).isEqualTo("sales@acme.example");
        assertThat(supplier.get("phone").isNull()).isTrue();
        assertThat(supplier.get("active").asBoolean()).isTrue();
        String id = supplier.get("id").asString();

        assertProblem(call(app, "POST", SUPPLIERS, admin, acme), 409, "CONFLICT");
        assertThat(call(app, "POST", SUPPLIERS, admin, Map.of("code", "X", "name", "X", "email", "not mail"))
                .statusCode()).isEqualTo(400);
        assertThat(call(app, "POST", SUPPLIERS, admin, Map.of("code", "X", "name", "X", "paymentTermsDays", 400))
                .statusCode()).isEqualTo(400);
        assertThat(call(app, "POST", SUPPLIERS, admin, Map.of("code", "X", "name", "X",
                "categoryId", UUID.randomUUID())).statusCode()).isEqualTo(422);
        created(SUPPLIERS, Map.of("code", "BOLT", "name", "Bolt and Nut"));

        assertThat(items(SUPPLIERS + "?search=acme")).containsExactly("ACME-1");
        assertThat(items(SUPPLIERS + "?categoryId=" + tools)).containsExactly("ACME-1");
        assertThat(items(SUPPLIERS + "?sort=name&direction=desc")).containsExactly("BOLT", "ACME-1");

        JsonNode changed = json(ok(call(app, "PUT", SUPPLIERS + "/" + id, admin,
                Map.of("name", "Acme Tools Ltd", "contactName", "Ravi"))));
        assertThat(changed.get("category").isNull()).isTrue();
        assertThat(changed.get("email").isNull()).isTrue();
        assertThat(changed.get("contactName").asString()).isEqualTo("Ravi");

        assertThat(json(ok(call(app, "POST", SUPPLIERS + "/" + id + "/deactivate", admin, null)))
                .get("active").asBoolean()).isFalse();
        assertThat(call(app, "POST", SUPPLIERS + "/" + id + "/deactivate", admin, null).statusCode()).isEqualTo(200);
        assertThat(items(SUPPLIERS + "?active=true")).containsExactly("BOLT");
        assertThat(jdbc.sql("select action from audit_events where action like 'supplier.%' ")
                .query(String.class).list()).containsExactlyInAnyOrder("supplier.category.created", "supplier.created",
                        "supplier.created", "supplier.updated", "supplier.deactivated");

        UUID other = otherOrganization();
        String stranger = user(other, "supplier.supplier.read", "supplier.supplier.manage");
        assertProblem(get(app, SUPPLIERS + "/" + id, stranger), 404, "NOT_FOUND");
        assertThat(json(ok(get(app, SUPPLIERS, stranger))).get("totalItems").asLong()).isZero();
        assertProblem(call(app, "POST", SUPPLIERS + "/" + id + "/activate", stranger, null), 404, "NOT_FOUND");
        assertThat(call(app, "POST", SUPPLIERS, stranger, Map.of("code", "X", "name", "X", "categoryId", tools))
                .statusCode()).isEqualTo(422);
        assertThat(call(app, "POST", SUPPLIERS, stranger, Map.of("code", "ACME-1", "name", "Theirs")).statusCode())
                .isEqualTo(201);
    }

    @Test
    void aSupplierSellsProductsThatInventoryKnows() throws Exception {
        String acme = id(created(SUPPLIERS, Map.of("code", "ACME", "name", "Acme")));
        String bolt = id(created(SUPPLIERS, Map.of("code", "BOLT", "name", "Bolt")));
        String products = SUPPLIERS + "/" + acme + "/products/";

        JsonNode added = json(ok(call(app, "PUT", products + saw, admin, Map.of("leadTimeDays", 7))));
        assertThat(added.get("product").get("code").asString()).isEqualTo("SAW");
        assertThat(added.get("purchaseUnit").isNull()).isTrue();
        ok(call(app, "PUT", products + hammer, admin,
                Map.of("supplierProductCode", "AC-778", "leadTimeDays", 3, "purchaseUnitId", box)));
        JsonNode list = json(ok(get(app, SUPPLIERS + "/" + acme + "/products", admin)));
        assertThat(list.valueStream().map(item -> item.get("product").get("code").asString()))
                .containsExactly("HAM", "SAW");
        assertThat(list.get(0).get("purchaseUnit").get("code").asString()).isEqualTo("BOX");
        assertThat(list.get(0).get("supplierProductCode").asString()).isEqualTo("AC-778");
        assertThat(json(ok(get(app, SUPPLIERS + "/" + acme, admin))).get("productCount").asLong()).isEqualTo(2);

        String kg = id(created("/api/v1/inventory/units", Map.of("code", "KG", "name", "Kilogram", "decimalPlaces", 3)));
        assertProblem(call(app, "PUT", products + hammer, admin, Map.of("purchaseUnitId", kg)), 422, "UNPROCESSABLE_CONTENT");
        assertProblem(call(app, "PUT", products + UUID.randomUUID(), admin, Map.of()), 422, "UNPROCESSABLE_CONTENT");
        assertThat(call(app, "PUT", products + hammer, admin, Map.of("leadTimeDays", -1)).statusCode()).isEqualTo(400);

        ok(call(app, "PUT", SUPPLIERS + "/" + bolt + "/products/" + hammer, admin, Map.of("leadTimeDays", 10)));
        JsonNode sellers = json(ok(get(app, "/api/v1/supplier/product-suppliers?productId=" + hammer, admin)));
        assertThat(sellers.valueStream().map(item -> item.get("supplier").get("code").asString()))
                .containsExactly("ACME", "BOLT");

        SupplierLookup lookup = app.getBean(SupplierLookup.class);
        UUID acmeId = UUID.fromString(acme);
        assertThat(lookup.supplied(organization, acmeId, UUID.fromString(hammer)).orElseThrow().leadTimeDays())
                .isEqualTo(3);
        assertThat(lookup.supplied(UUID.randomUUID(), acmeId, UUID.fromString(hammer))).isEmpty();
        ok(call(app, "POST", SUPPLIERS + "/" + bolt + "/deactivate", admin, null));
        assertThat(lookup.suppliersOf(organization, UUID.fromString(hammer)))
                .extracting(product -> product.supplier().code()).containsExactly("ACME");
        assertThatThrownBy(() -> lookup.requireActive(organization, UUID.fromString(bolt)))
                .isInstanceOfSatisfying(SupplierNotUsableException.class,
                        refused -> assertThat(refused.reason()).isEqualTo(SupplierNotUsableException.Reason.INACTIVE));
        assertThatThrownBy(() -> lookup.requireActive(UUID.randomUUID(), acmeId))
                .isInstanceOfSatisfying(SupplierNotUsableException.class,
                        refused -> assertThat(refused.reason()).isEqualTo(SupplierNotUsableException.Reason.NOT_FOUND));

        ok(call(app, "POST", "/api/v1/inventory/products/" + saw + "/deactivate", admin, null));
        ok(call(app, "PUT", products + saw, admin, Map.of("leadTimeDays", 8)));
        assertProblem(call(app, "PUT", SUPPLIERS + "/" + bolt + "/products/" + saw, admin, Map.of()), 422, "UNPROCESSABLE_CONTENT");

        assertThat(call(app, "DELETE", products + saw, admin, null).statusCode()).isEqualTo(204);
        assertProblem(call(app, "DELETE", products + saw, admin, null), 404, "NOT_FOUND");
        assertThat(jdbc.sql("select action from audit_events where action like 'supplier.product.%' ")
                .query(String.class).list()).containsExactlyInAnyOrder("supplier.product.added", "supplier.product.added",
                        "supplier.product.added", "supplier.product.changed", "supplier.product.removed");

        UUID other = otherOrganization();
        String stranger = user(other, "supplier.supplier.read", "supplier.supplier.manage");
        assertProblem(get(app, SUPPLIERS + "/" + acme + "/products", stranger), 404, "NOT_FOUND");
        assertThat(json(ok(get(app, "/api/v1/supplier/product-suppliers?productId=" + hammer, stranger)))
                .isEmpty()).isTrue();
        String theirs = id(created(SUPPLIERS, Map.of("code", "OWN", "name", "Own"), stranger));
        assertProblem(call(app, "PUT", SUPPLIERS + "/" + theirs + "/products/" + hammer, stranger, Map.of()), 422, "UNPROCESSABLE_CONTENT");
    }

    @Test
    void permissionsAndAnInactiveModuleAreEnforced() throws Exception {
        String acme = id(created(SUPPLIERS, Map.of("code", "ACME", "name", "Acme")));
        String reader = user(null, "supplier.supplier.read");
        assertThat(json(ok(get(app, SUPPLIERS + "/" + acme, reader))).get("code").asString()).isEqualTo("ACME");
        assertThat(call(app, "POST", SUPPLIERS, reader, Map.of("code", "X", "name", "X")).statusCode()).isEqualTo(403);
        assertThat(call(app, "PUT", SUPPLIERS + "/" + acme + "/products/" + hammer, reader, Map.of()).statusCode())
                .isEqualTo(403);
        assertThat(call(app, "POST", CATEGORIES, reader, Map.of("code", "X", "name", "X")).statusCode()).isEqualTo(403);
        String nobody = user(null, "inventory.catalog.read");
        assertThat(get(app, SUPPLIERS, nobody).statusCode()).isEqualTo(403);

        assertProblem(call(app, "POST", "/api/v1/platform/modules/medusa-inventory/deactivate", admin, null), 409,
                "MODULE_HAS_ACTIVE_DEPENDENTS");
        ok(call(app, "POST", "/api/v1/platform/modules/medusa-supplier/deactivate", admin, null));
        try {
            assertProblem(get(app, SUPPLIERS, admin), 403, "MODULE_INACTIVE");
            assertProblem(call(app, "POST", SUPPLIERS, admin, Map.of("code", "X", "name", "X")), 403, "MODULE_INACTIVE");
            assertProblem(call(app, "PUT", SUPPLIERS + "/" + acme + "/products/" + hammer, admin, Map.of()), 403,
                    "MODULE_INACTIVE");
            assertProblem(get(app, CATEGORIES, admin), 403, "MODULE_INACTIVE");
        } finally {
            ok(call(app, "POST", "/api/v1/platform/modules/medusa-supplier/activate", admin, null));
        }
    }

    private static List<String> items(String path) throws Exception {
        return json(ok(get(app, path, admin))).get("items").valueStream()
                .map(item -> item.get("code").asString()).toList();
    }

    private static UUID otherOrganization() {
        UUID other = UUID.randomUUID();
        jdbc.sql("insert into organizations values (:id, :code, 'Other', true, now(), now())")
                .param("id", other).param("code", "other-" + other.toString().substring(0, 8)).update();
        return other;
    }

    private static String user(UUID organizationId, String... permissions) throws Exception {
        String name = "user-" + UUID.randomUUID().toString().substring(0, 8);
        String id = id(ok(call(app, "POST", "/api/v1/platform/users", admin,
                Map.of("username", name, "email", name + "@example.com", "password", PASSWORD)), 201));
        List<Object> roles = new ArrayList<>();
        for (String key : permissions) {
            roles.add(createRole(app, name + "-" + key, key));
        }
        ok(call(app, "PUT", "/api/v1/platform/users/" + id + "/roles", admin, Map.of("roleIds", roles)));
        if (organizationId != null) {
            jdbc.sql("update user_organizations set organization_id = :organization where user_id = :user")
                    .param("organization", organizationId).param("user", UUID.fromString(id)).update();
        }
        return token(app, name);
    }

    private static HttpResponse<String> created(String path, Map<String, Object> body) throws Exception {
        return created(path, body, admin);
    }

    private static HttpResponse<String> created(String path, Map<String, Object> body, String token) throws Exception {
        return ok(call(app, "POST", path, token, body), 201);
    }

    private static HttpResponse<String> ok(HttpResponse<String> response) {
        return ok(response, 200);
    }

    private static HttpResponse<String> ok(HttpResponse<String> response, int status) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        return response;
    }

    private static String id(HttpResponse<String> response) {
        return json(response).get("id").asString();
    }
}
