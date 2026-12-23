package com.medusa.application;

import static com.medusa.application.TestApi.assertProblem;
import static com.medusa.application.TestApi.call;
import static com.medusa.application.TestApi.get;
import static com.medusa.application.TestApi.json;
import static com.medusa.application.TestApi.PASSWORD;
import static com.medusa.application.TestApi.token;
import static com.medusa.application.TestInstance.createRole;
import static org.assertj.core.api.Assertions.assertThat;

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

/** Customers with their contacts and delivery addresses (V2 Phase 8, Step 2). */
@Testcontainers(disabledWithoutDocker = true)
class CustomerModuleIT {

    private static final String CUSTOMERS = "/api/v1/sales/customers";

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
        assertProblem(call(app, "POST", "/api/v1/platform/modules/medusa-sales/activate", admin, null), 409,
                "MODULE_DEPENDENCIES_INACTIVE");
        for (String module : List.of("medusa-warehouse", "medusa-inventory", "medusa-sales")) {
            ok(call(app, "POST", "/api/v1/platform/modules/" + module + "/activate", admin, null));
        }
    }

    @AfterAll
    static void stop() {
        if (app != null) {
            app.close();
        }
    }

    @BeforeEach
    void clean() {
        jdbc.sql("truncate sales_return_lines, sales_returns, sales_dispatch_lines, sales_dispatches, sales_order_lines, sales_orders, sales_customer_contacts, sales_customer_addresses, sales_customers").update();
    }

    @Test
    void aCustomerIsCreatedFoundChangedAndDeactivated() throws Exception {
        JsonNode made = json(created(Map.of("code", " shop-1 ", "name", " Corner Shop ", "email", "Owner@Shop.IN",
                "paymentTermsDays", 30)));
        String id = made.get("id").asString();
        assertThat(made.get("code").asString()).isEqualTo("SHOP-1");
        assertThat(made.get("name").asString()).isEqualTo("Corner Shop");
        assertThat(made.get("email").asString()).isEqualTo("owner@shop.in");
        assertThat(made.get("active").asBoolean()).isTrue();
        assertThat(made.get("addresses").isEmpty()).isTrue();
        created(Map.of("code", "MART", "name", "Super Mart", "phone", "+91 20 5555"));
        assertProblem(call(app, "POST", CUSTOMERS, admin, Map.of("code", "SHOP-1", "name", "Again")), 409, "CONFLICT");
        assertProblem(call(app, "POST", CUSTOMERS, admin, Map.of("code", "bad code", "name", "X")), 400, "VALIDATION_FAILED");

        assertThat(codes(CUSTOMERS + "?search=mart")).containsExactly("MART");
        assertThat(codes(CUSTOMERS + "?search=owner@")).containsExactly("SHOP-1");
        assertThat(codes(CUSTOMERS + "?sort=name&direction=desc")).containsExactly("MART", "SHOP-1");

        JsonNode changed = json(ok(call(app, "PUT", CUSTOMERS + "/" + id, admin,
                Map.of("name", "Corner Shop Pvt Ltd", "taxNumber", "27ABCDE1234F1Z5"))));
        assertThat(changed.get("name").asString()).isEqualTo("Corner Shop Pvt Ltd");
        assertThat(changed.get("email").isNull()).isTrue();
        assertThat(changed.get("code").asString()).isEqualTo("SHOP-1");

        assertThat(json(ok(call(app, "POST", CUSTOMERS + "/" + id + "/deactivate", admin, null)))
                .get("active").asBoolean()).isFalse();
        ok(call(app, "POST", CUSTOMERS + "/" + id + "/deactivate", admin, null));
        assertThat(codes(CUSTOMERS + "?active=true")).containsExactly("MART");
        assertThat(jdbc.sql("select action from audit_events where action like 'sales.customer.%'")
                .query(String.class).list()).containsExactlyInAnyOrder("sales.customer.created",
                        "sales.customer.created", "sales.customer.updated", "sales.customer.deactivated");
    }

    @Test
    void contactsAndAddressesAreKeptChangedAndRemoved() throws Exception {
        // Primary and default may be left out.
        JsonNode bare = json(created(Map.of("code", "BARE", "name", "Bare",
                "contacts", List.of(Map.of("name", "Only")),
                "addresses", List.of(Map.of("label", "A", "line1", "1 Road", "city", "Goa", "country", "IN")))));
        assertThat(bare.get("contacts").get(0).get("primary").asBoolean()).isFalse();
        assertThat(bare.get("addresses").get(0).get("defaultAddress").asBoolean()).isTrue();

        JsonNode made = json(created(Map.of("code", "SHOP", "name", "Shop",
                "contacts", List.of(contact(null, "Asha", true), contact(null, "Vikram", false)),
                "addresses", List.of(address(null, "Head office", "Pune", false),
                        address(null, "Store", "Mumbai", false)))));
        String id = made.get("id").asString();
        assertThat(made.get("contacts").valueStream().map(contact -> contact.get("name").asString()))
                .containsExactly("Asha", "Vikram");
        JsonNode addresses = made.get("addresses");
        assertThat(addresses.get(0).get("defaultAddress").asBoolean()).isTrue();
        assertThat(addresses.get(1).get("defaultAddress").asBoolean()).isFalse();
        assertThat(addresses.get(0).get("country").asString()).isEqualTo("IN");
        String pune = addresses.get(0).get("id").asString();
        String mumbai = addresses.get(1).get("id").asString();
        String asha = made.get("contacts").get(0).get("id").asString();
        assertThat(json(ok(get(app, CUSTOMERS + "?search=shop", admin))).get("items").get(0).get("city").asString()).isEqualTo("Pune");

        // Mumbai becomes the default and comes first; Pune is removed; Asha is kept with her ID.
        JsonNode changed = json(ok(call(app, "PUT", CUSTOMERS + "/" + id, admin, Map.of("name", "Shop",
                "contacts", List.of(contact(asha, "Asha R", false), contact(null, "Meera", true)),
                "addresses", List.of(address(mumbai, "Store", "Mumbai", true), address(null, "Depot", "Nashik", false))))));
        assertThat(changed.get("updatedAt").asString()).isNotEqualTo(made.get("updatedAt").asString());
        assertThat(changed.get("contacts").get(0).get("id").asString()).isEqualTo(asha);
        assertThat(changed.get("contacts").get(0).get("name").asString()).isEqualTo("Asha R");
        assertThat(changed.get("contacts").get(1).get("primary").asBoolean()).isTrue();
        assertThat(changed.get("addresses").get(0).get("id").asString()).isEqualTo(mumbai);
        assertThat(changed.get("addresses").get(0).get("defaultAddress").asBoolean()).isTrue();
        assertThat(changed.get("addresses").valueStream().map(address -> address.get("city").asString()))
                .containsExactly("Mumbai", "Nashik");
        assertThat(jdbc.sql("select count(*) from sales_customer_addresses where id = :id")
                .param("id", UUID.fromString(pune)).query(Long.class).single()).isZero();

        assertProblem(call(app, "PUT", CUSTOMERS + "/" + id, admin, Map.of("name", "Shop",
                "addresses", List.of(address(null, "A", "X", true), address(null, "B", "Y", true)))),
                422, "UNPROCESSABLE_CONTENT");
        assertProblem(call(app, "PUT", CUSTOMERS + "/" + id, admin, Map.of("name", "Shop",
                "contacts", List.of(contact(null, "A", true), contact(null, "B", true)))), 422, "UNPROCESSABLE_CONTENT");
        assertProblem(call(app, "PUT", CUSTOMERS + "/" + id, admin, Map.of("name", "Shop",
                "addresses", List.of(address(pune, "Gone", "Pune", false)))), 422, "UNPROCESSABLE_CONTENT");
        assertProblem(call(app, "PUT", CUSTOMERS + "/" + id, admin, Map.of("name", "Shop",
                "addresses", List.of(address(mumbai, "A", "X", false), address(mumbai, "B", "Y", false)))),
                422, "UNPROCESSABLE_CONTENT");
        Map<String, Object> badCountry = address(null, "A", "X", false);
        badCountry.put("country", "IND");
        assertProblem(call(app, "PUT", CUSTOMERS + "/" + id, admin, Map.of("name", "Shop",
                "addresses", List.of(badCountry))), 400, "VALIDATION_FAILED");
        assertThat(json(ok(get(app, CUSTOMERS + "/" + id, admin))).get("addresses").size()).isEqualTo(2);

        // An address of another customer cannot be taken over.
        String other = json(created(Map.of("code", "OTHER", "name", "Other",
                "addresses", List.of(address(null, "Only", "Goa", false))))).get("id").asString();
        assertProblem(call(app, "PUT", CUSTOMERS + "/" + other, admin, Map.of("name", "Other",
                "addresses", List.of(address(mumbai, "Stolen", "Mumbai", false)))), 422, "UNPROCESSABLE_CONTENT");

        JsonNode emptied = json(ok(call(app, "PUT", CUSTOMERS + "/" + id, admin, Map.of("name", "Shop"))));
        assertThat(emptied.get("addresses").isEmpty()).isTrue();
        assertThat(emptied.get("contacts").isEmpty()).isTrue();
    }

    @Test
    void otherOrganizationsPermissionsAndAnInactiveModuleAreEnforced() throws Exception {
        String id = json(created(Map.of("code", "SHOP", "name", "Shop"))).get("id").asString();

        UUID other = UUID.randomUUID();
        jdbc.sql("insert into organizations values (:id, :code, 'Other', true, now(), now())")
                .param("id", other).param("code", "other-" + other.toString().substring(0, 8)).update();
        String stranger = user(other, "sales.customer.read", "sales.customer.manage");
        assertProblem(get(app, CUSTOMERS + "/" + id, stranger), 404, "NOT_FOUND");
        assertThat(json(ok(get(app, CUSTOMERS, stranger))).get("totalItems").asLong()).isZero();
        assertProblem(call(app, "PUT", CUSTOMERS + "/" + id, stranger, Map.of("name", "Mine")), 404, "NOT_FOUND");
        assertProblem(call(app, "POST", CUSTOMERS + "/" + id + "/deactivate", stranger, null), 404, "NOT_FOUND");
        assertThat(call(app, "POST", CUSTOMERS, stranger, Map.of("code", "SHOP", "name", "Theirs")).statusCode())
                .isEqualTo(201);

        String reader = user(null, "sales.customer.read");
        assertThat(json(ok(get(app, CUSTOMERS + "/" + id, reader))).get("code").asString()).isEqualTo("SHOP");
        assertThat(call(app, "POST", CUSTOMERS, reader, Map.of("code", "X", "name", "X")).statusCode()).isEqualTo(403);
        assertThat(call(app, "PUT", CUSTOMERS + "/" + id, reader, Map.of("name", "X")).statusCode()).isEqualTo(403);
        assertThat(get(app, CUSTOMERS, user(null, "inventory.catalog.read")).statusCode()).isEqualTo(403);

        assertProblem(call(app, "POST", "/api/v1/platform/modules/medusa-inventory/deactivate", admin, null), 409,
                "MODULE_HAS_ACTIVE_DEPENDENTS");
        ok(call(app, "POST", "/api/v1/platform/modules/medusa-sales/deactivate", admin, null));
        try {
            assertProblem(get(app, CUSTOMERS, admin), 403, "MODULE_INACTIVE");
            assertProblem(call(app, "POST", CUSTOMERS, admin, Map.of("code", "X", "name", "X")), 403, "MODULE_INACTIVE");
        } finally {
            ok(call(app, "POST", "/api/v1/platform/modules/medusa-sales/activate", admin, null));
        }
    }

    private static Map<String, Object> contact(String id, String name, boolean primary) {
        Map<String, Object> contact = new HashMap<>();
        contact.put("id", id);
        contact.put("name", name);
        contact.put("role", "Buyer");
        contact.put("email", name.toLowerCase().replace(' ', '.') + "@shop.in");
        contact.put("primary", primary);
        return contact;
    }

    private static Map<String, Object> address(String id, String label, String city, boolean defaultAddress) {
        Map<String, Object> address = new HashMap<>();
        address.put("id", id);
        address.put("label", label);
        address.put("line1", "12 Main Road");
        address.put("city", city);
        address.put("postalCode", "411001");
        address.put("country", " in ");
        address.put("defaultAddress", defaultAddress);
        return address;
    }

    private static List<String> codes(String path) throws Exception {
        return json(ok(get(app, path, admin))).get("items").valueStream()
                .map(item -> item.get("code").asString()).toList();
    }

    private static String user(UUID organizationId, String... permissions) throws Exception {
        String name = "user-" + UUID.randomUUID().toString().substring(0, 8);
        String id = json(ok(call(app, "POST", "/api/v1/platform/users", admin,
                Map.of("username", name, "email", name + "@example.com", "password", PASSWORD)), 201)).get("id").asString();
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

    private static HttpResponse<String> created(Map<String, Object> body) throws Exception {
        return ok(call(app, "POST", CUSTOMERS, admin, body), 201);
    }

    private static HttpResponse<String> ok(HttpResponse<String> response) {
        return ok(response, 200);
    }

    private static HttpResponse<String> ok(HttpResponse<String> response, int status) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        return response;
    }
}
