package com.medusa.application;

import static com.medusa.application.TestApi.assertProblem;
import static com.medusa.application.TestApi.call;
import static com.medusa.application.TestApi.get;
import static com.medusa.application.TestApi.json;
import static com.medusa.application.TestApi.PASSWORD;
import static com.medusa.application.TestApi.token;
import static com.medusa.application.TestInstance.createRole;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.net.http.HttpRequest;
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
import tools.jackson.databind.json.JsonMapper;

/** Sales orders: draft, confirmed with stock reserved, cancelled (V2 Phase 8, Step 3). */
@Testcontainers(disabledWithoutDocker = true)
class SalesOrderIT {

    private static final String ORDERS = "/api/v1/sales/orders";
    private static final String INVENTORY = "/api/v1/inventory/";

    @Container
    static final PostgreSQLContainer POSTGRES = TestInstance.postgres();

    private static ConfigurableApplicationContext app;
    private static JdbcClient jdbc;
    private static String admin;

    private String warehouse;
    private String pcs;
    private String box;
    private String hammer;
    private String saw;
    private String shop;
    private String store;
    private String depot;

    @BeforeAll
    static void start() throws Exception {
        app = TestInstance.startDevelopment(POSTGRES, "acme");
        jdbc = app.getBean(JdbcClient.class);
        admin = token(app);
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
    void data() throws Exception {
        jdbc.sql("""
                truncate sales_return_lines, sales_returns, sales_dispatch_lines, sales_dispatches, sales_order_lines, sales_orders, sales_number_sequences, sales_customer_contacts,
                    sales_customer_addresses, sales_customers, inventory_stock_commands, inventory_stock_movements,
                    inventory_stock_balances, inventory_stock_reservations, inventory_stock_hold_changes, inventory_stock_holds, inventory_stock_document_lines,
                    inventory_stock_documents, inventory_product_units, inventory_products, inventory_categories,
                    inventory_units, warehouse_warehouses""").update();
        warehouse = id(created("/api/v1/warehouse/warehouses", Map.of("code", "MAIN", "name", "Main")));
        pcs = id(created(INVENTORY + "units", Map.of("code", "PCS", "name", "Piece", "decimalPlaces", 0)));
        box = id(created(INVENTORY + "units", Map.of("code", "BOX", "name", "Box", "decimalPlaces", 0)));
        hammer = id(created(INVENTORY + "products", Map.of("code", "HAM", "name", "Hammer", "baseUnitId", pcs,
                "units", List.of(Map.of("unitId", box, "factor", 12)))));
        saw = id(created(INVENTORY + "products", Map.of("code", "SAW", "name", "Saw", "baseUnitId", pcs)));
        JsonNode customer = json(created("/api/v1/sales/customers", Map.of("code", "SHOP", "name", "Shop",
                "addresses", List.of(address("Store", "Mumbai"), address("Depot", "Nashik")))));
        shop = customer.get("id").asString();
        store = customer.get("addresses").get(0).get("id").asString();
        depot = customer.get("addresses").get(1).get("id").asString();
        receive(hammer, "30");
        receive(saw, "5");
    }

    @Test
    void anOrderIsDraftedConfirmedWithStockReservedAndCancelled() throws Exception {
        JsonNode draft = json(created(ORDERS, order(Map.of(), line(hammer, box, "2"), line(saw, pcs, "1"))));
        String id = draft.get("id").asString();
        assertThat(draft.get("number").asString()).isEqualTo("SO-00001");
        assertThat(draft.get("status").asString()).isEqualTo("DRAFT");
        assertThat(draft.get("address").get("label").asString()).isEqualTo("Store");
        assertThat(draft.get("fullyReserved").asBoolean()).isFalse();
        assertThat(draft.get("lines").get(0).get("baseQuantity").isNull()).isTrue();
        assertAvailable(hammer, "30");

        JsonNode changed = json(ok(call(app, "PUT", ORDERS + "/" + id, admin,
                order(Map.of("deliveryAddressId", depot, "customerReference", "PO-778"), line(hammer, box, "2")))));
        assertThat(changed.get("address").get("city").asString()).isEqualTo("Nashik");
        assertThat(changed.get("lines").size()).isEqualTo(1);

        JsonNode confirmed = json(ok(call(app, "POST", ORDERS + "/" + id + "/confirm", admin, null)));
        assertThat(confirmed.get("status").asString()).isEqualTo("CONFIRMED");
        assertThat(confirmed.get("fullyReserved").asBoolean()).isTrue();
        JsonNode line = confirmed.get("lines").get(0);
        assertThat(line.get("baseQuantity").decimalValue()).isEqualByComparingTo("24");
        assertThat(line.get("reserved").decimalValue()).isEqualByComparingTo("24");
        assertThat(line.get("baseUnit").get("code").asString()).isEqualTo("PCS");
        assertAvailable(hammer, "6");

        assertProblem(call(app, "POST", ORDERS + "/" + id + "/confirm", admin, null), 409, "CONFLICT");
        assertProblem(call(app, "PUT", ORDERS + "/" + id, admin, order(Map.of(), line(hammer, pcs, "1"))), 409,
                "CONFLICT");
        // The customer's address changes; the order keeps its copy.
        ok(call(app, "PUT", "/api/v1/sales/customers/" + shop, admin, Map.of("name", "Shop",
                "addresses", List.of(address("Only", "Goa")))));
        assertThat(json(ok(get(app, ORDERS + "/" + id, admin))).get("address").get("city").asString())
                .isEqualTo("Nashik");

        JsonNode cancelled = json(ok(call(app, "POST", ORDERS + "/" + id + "/cancel", admin, null)));
        assertThat(cancelled.get("status").asString()).isEqualTo("CANCELLED");
        assertThat(cancelled.get("lines").get(0).get("reserved").decimalValue()).isEqualByComparingTo("0");
        assertAvailable(hammer, "30");
        assertProblem(call(app, "POST", ORDERS + "/" + id + "/cancel", admin, null), 409, "CONFLICT");
        assertThat(reservationMismatches()).isZero();
        assertThat(jdbc.sql("select action from audit_events where target = :target order by created_at")
                .param("target", "sales-order:" + id).query(String.class).list()).containsExactly("sales.order.created", "sales.order.updated",
                        "sales.order.confirmed", "sales.order.cancelled");
    }

    @Test
    void aShortOrderIsRefusedOrPartlyReservedAndToppedUpLater() throws Exception {
        String id = id(created(ORDERS, order(Map.of(), line(hammer, box, "3"), line(saw, pcs, "2"))));
        assertProblem(call(app, "POST", ORDERS + "/" + id + "/confirm", admin, null), 409, "CONFLICT");
        JsonNode still = json(ok(get(app, ORDERS + "/" + id, admin)));
        assertThat(still.get("status").asString()).isEqualTo("DRAFT");
        assertAvailable(hammer, "30");
        assertAvailable(saw, "5");

        JsonNode partly = json(ok(call(app, "POST", ORDERS + "/" + id + "/confirm", admin, Map.of("partial", true))));
        assertThat(partly.get("status").asString()).isEqualTo("CONFIRMED");
        assertThat(partly.get("fullyReserved").asBoolean()).isFalse();
        assertThat(partly.get("lines").get(0).get("reserved").decimalValue()).isEqualByComparingTo("30");
        assertThat(partly.get("lines").get(0).get("shortfall").decimalValue()).isEqualByComparingTo("6");
        assertThat(partly.get("lines").get(1).get("shortfall").decimalValue()).isEqualByComparingTo("0");
        assertAvailable(hammer, "0");

        // Nothing more is available: trying again changes nothing.
        assertThat(json(ok(call(app, "POST", ORDERS + "/" + id + "/reserve", admin, null)))
                .get("lines").get(0).get("shortfall").decimalValue()).isEqualByComparingTo("6");
        receive(hammer, "10");
        JsonNode topped = json(ok(call(app, "POST", ORDERS + "/" + id + "/reserve", admin, null)));
        assertThat(topped.get("fullyReserved").asBoolean()).isTrue();
        assertThat(topped.get("lines").get(0).get("reserved").decimalValue()).isEqualByComparingTo("36");
        assertAvailable(hammer, "4");
        assertThat(reservationMismatches()).isZero();
    }

    @Test
    void concurrentConfirmationsNeverOversell() throws Exception {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            ids.add(id(created(ORDERS, order(Map.of(), line(hammer, pcs, "4")))));
        }
        List<Callable<Integer>> confirms = new ArrayList<>();
        for (String id : ids) {
            confirms.add(() -> call(app, "POST", ORDERS + "/" + id + "/confirm", admin, null).statusCode());
        }
        List<Integer> answers = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(9)) {
            for (Future<Integer> answer : pool.invokeAll(confirms)) {
                answers.add(answer.get());
            }
        }
        assertThat(answers).containsOnly(200, 409);
        assertThat(answers.stream().filter(status -> status == 200)).hasSize(7);
        assertAvailable(hammer, "2");
        assertThat(jdbc.sql("select count(*) from sales_orders where status = 'CONFIRMED'").query(Long.class).single())
                .isEqualTo(7);
        assertThat(reservationMismatches()).isZero();
    }

    @Test
    void ordersNeedAnActiveCustomerTheirOwnAddressAndUsableLines() throws Exception {
        JsonNode other = json(created("/api/v1/sales/customers", Map.of("code", "OTHER", "name", "Other",
                "addresses", List.of(address("Far", "Delhi")))));
        String theirs = other.get("addresses").get(0).get("id").asString();
        assertProblem(call(app, "POST", ORDERS, admin, order(Map.of("deliveryAddressId", theirs),
                line(hammer, pcs, "1"))), 422, "UNPROCESSABLE_CONTENT");
        assertProblem(call(app, "POST", ORDERS, admin, order(Map.of(), line(hammer, box, "1.5"))), 422,
                "UNPROCESSABLE_CONTENT");
        assertProblem(call(app, "POST", ORDERS, admin, order(Map.of(), line(saw, box, "1"))), 422,
                "UNPROCESSABLE_CONTENT");

        // A customer without addresses can have a draft, but it cannot be confirmed.
        String bare = id(created("/api/v1/sales/customers", Map.of("code", "BARE", "name", "Bare")));
        Map<String, Object> request = order(Map.of(), line(hammer, pcs, "1"));
        request.put("customerId", bare);
        String draft = id(created(ORDERS, request));
        assertProblem(call(app, "POST", ORDERS + "/" + draft + "/confirm", admin, null), 422, "UNPROCESSABLE_CONTENT");

        String id = id(created(ORDERS, order(Map.of(), line(hammer, pcs, "1"))));
        ok(call(app, "POST", "/api/v1/sales/customers/" + shop + "/deactivate", admin, null));
        assertProblem(call(app, "POST", ORDERS + "/" + id + "/confirm", admin, null), 422, "UNPROCESSABLE_CONTENT");
        assertProblem(call(app, "POST", ORDERS, admin, order(Map.of(), line(hammer, pcs, "1"))), 422,
                "UNPROCESSABLE_CONTENT");
        assertAvailable(hammer, "30");
    }

    @Test
    void otherOrganizationsPermissionsAndAnInactiveModuleAreEnforced() throws Exception {
        String id = id(created(ORDERS, order(Map.of(), line(hammer, pcs, "1"))));
        UUID other = UUID.randomUUID();
        jdbc.sql("insert into organizations values (:id, :code, 'Other', true, now(), now())")
                .param("id", other).param("code", "other-" + other.toString().substring(0, 8)).update();
        String stranger = user(other, "sales.order.read", "sales.order.manage", "sales.customer.read");
        assertProblem(get(app, ORDERS + "/" + id, stranger), 404, "NOT_FOUND");
        assertProblem(call(app, "POST", ORDERS + "/" + id + "/confirm", stranger, null), 404, "NOT_FOUND");
        assertThat(json(ok(get(app, ORDERS, stranger))).get("totalItems").asLong()).isZero();
        assertProblem(call(app, "POST", ORDERS, stranger, order(Map.of(), line(hammer, pcs, "1"))), 422,
                "UNPROCESSABLE_CONTENT");
        assertThat(json(ok(get(app, "/api/v1/sales/availability?warehouseId=" + warehouse + "&productId=" + hammer,
                stranger))).isEmpty()).isTrue();

        String reader = user(null, "sales.order.read");
        assertThat(json(ok(get(app, ORDERS + "/" + id, reader))).get("number").asString()).isEqualTo("SO-00001");
        assertThat(call(app, "POST", ORDERS + "/" + id + "/confirm", reader, null).statusCode()).isEqualTo(403);
        assertThat(call(app, "POST", ORDERS, reader, order(Map.of(), line(hammer, pcs, "1"))).statusCode())
                .isEqualTo(403);
        assertThat(get(app, ORDERS, user(null, "sales.customer.read")).statusCode()).isEqualTo(403);

        ok(call(app, "POST", "/api/v1/platform/modules/medusa-sales/deactivate", admin, null));
        try {
            assertProblem(get(app, ORDERS, admin), 403, "MODULE_INACTIVE");
            assertProblem(call(app, "POST", ORDERS + "/" + id + "/confirm", admin, null), 403, "MODULE_INACTIVE");
        } finally {
            ok(call(app, "POST", "/api/v1/platform/modules/medusa-sales/activate", admin, null));
        }
        assertAvailable(hammer, "30");
    }

    private Map<String, Object> order(Map<String, Object> extra, Map<?, ?>... lines) {
        Map<String, Object> order = new HashMap<>(extra);
        order.put("customerId", shop);
        order.put("warehouseId", warehouse);
        order.put("lines", List.of(lines));
        return order;
    }

    private static Map<String, Object> line(String product, String unit, String quantity) {
        return Map.of("productId", product, "unitId", unit, "quantity", new BigDecimal(quantity));
    }

    private static Map<String, Object> address(String label, String city) {
        return Map.of("label", label, "line1", "1 Main Road", "city", city, "country", "IN");
    }

    private void assertAvailable(String product, String available) throws Exception {
        JsonNode found = json(ok(get(app, "/api/v1/sales/availability?warehouseId=" + warehouse + "&productId="
                + product, admin)));
        assertThat(found.get(0).get("available").decimalValue()).isEqualByComparingTo(available);
    }

    private void receive(String product, String quantity) throws Exception {
        Map<String, Object> body = Map.of("warehouseId", warehouse, "lines",
                List.of(Map.of("productId", product, "unitId", pcs, "quantity", quantity)));
        HttpResponse<String> response = TestApi.send(TestApi.request(app, INVENTORY + "receipts")
                .header("Authorization", "Bearer " + admin)
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .POST(HttpRequest.BodyPublishers.ofString(JsonMapper.builder().build().writeValueAsString(body))));
        ok(response, 201);
    }

    private static long reservationMismatches() throws Exception {
        return json(ok(get(app, INVENTORY + "reconciliation", admin))).get("reservationDiscrepancies").asLong();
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
        return ok(call(app, "POST", path, admin, body), 201);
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
