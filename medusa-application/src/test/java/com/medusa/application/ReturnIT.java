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

/** Customer returns: dispatched goods received back exactly once (V2 Phase 8, Step 5). */
@Testcontainers(disabledWithoutDocker = true)
class ReturnIT {

    private static final String ORDERS = "/api/v1/sales/orders";
    private static final String INVENTORY = "/api/v1/inventory/";
    private static final String DISPATCHES = "/api/v1/sales/dispatches";
    private static final String RETURNS = "/api/v1/sales/returns";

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
    void dispatchedGoodsComeBackOnceAndNeverMoreThanWasSent() throws Exception {
        String order = confirmed(line(hammer, box, "2"), line(saw, pcs, "1"));
        dispatched(order, send(1, "24"), send(2, "1"));
        assertStock(hammer, "6", "0");
        String path = ORDERS + "/" + order + "/returns";

        JsonNode draft = json(created(path, giveBack("Damaged in transit", send(1, "5"))));
        String first = draft.get("id").asString();
        assertThat(draft.get("number").asString()).isEqualTo("RT-00001");
        assertThat(draft.get("status").asString()).isEqualTo("DRAFT");
        assertStock(hammer, "6", "0");

        JsonNode posted = json(ok(call(app, "POST", RETURNS + "/" + first + "/post", admin, null)));
        assertThat(posted.get("status").asString()).isEqualTo("POSTED");
        assertThat(posted.get("lines").get(0).get("returned").decimalValue()).isEqualByComparingTo("5");
        assertStock(hammer, "11", "0");
        JsonNode again = json(ok(call(app, "POST", RETURNS + "/" + first + "/post", admin, null)));
        assertThat(again.get("stockDocumentId").asString()).isEqualTo(posted.get("stockDocumentId").asString());
        assertStock(hammer, "11", "0");
        assertProblem(call(app, "PUT", RETURNS + "/" + first, admin, giveBack("x", send(1, "1"))), 409, "CONFLICT");

        JsonNode afterOne = json(ok(get(app, ORDERS + "/" + order, admin)));
        assertThat(afterOne.get("status").asString()).isEqualTo("DISPATCHED");
        assertThat(afterOne.get("lines").get(0).get("returned").decimalValue()).isEqualByComparingTo("5");
        assertThat(afterOne.get("returns").size()).isEqualTo(1);

        assertProblem(call(app, "POST", path, admin, giveBack("Wrong item", send(1, "20"))), 422,
                "UNPROCESSABLE_CONTENT");
        String rest = id(created(path, giveBack("Wrong item", send(1, "19"), send(2, "1"))));
        ok(call(app, "POST", RETURNS + "/" + rest + "/post", admin, null));
        assertStock(hammer, "30", "0");
        assertStock(saw, "5", "0");
        assertProblem(call(app, "POST", path, admin, giveBack("Again", send(1, "1"))), 422, "UNPROCESSABLE_CONTENT");
        assertThat(receiptDocuments()).isEqualTo(2);
        assertThat(json(ok(get(app, RETURNS + "?salesOrderId=" + order, admin))).get("totalItems").asLong())
                .isEqualTo(2);
        assertThat(reservationMismatches()).isZero();
    }

    @Test
    void onlyDispatchedOrdersTakeReturnsAndDraftsCannotTogetherGiveBackTooMuch() throws Exception {
        String draftOrder = id(created(ORDERS, order(Map.of(), line(hammer, pcs, "5"))));
        assertProblem(call(app, "POST", ORDERS + "/" + draftOrder + "/returns", admin,
                giveBack("x", send(1, "1"))), 409, "CONFLICT");
        String confirmedOnly = confirmed(line(hammer, pcs, "5"));
        assertProblem(call(app, "POST", ORDERS + "/" + confirmedOnly + "/returns", admin,
                giveBack("x", send(1, "1"))), 409, "CONFLICT");
        assertProblem(call(app, "POST", ORDERS + "/" + confirmedOnly + "/returns", admin,
                Map.of("lines", List.of(send(1, "1")))), 400, "VALIDATION_FAILED");

        // A closed order still takes returns of what was dispatched.
        String order = confirmed(line(saw, pcs, "4"));
        dispatched(order, send(1, "3"));
        ok(call(app, "POST", ORDERS + "/" + order + "/close", admin, null));
        String path = ORDERS + "/" + order + "/returns";
        assertProblem(call(app, "POST", path, admin, giveBack("x", send(1, "4"))), 422, "UNPROCESSABLE_CONTENT");
        assertProblem(call(app, "POST", path, admin, giveBack("x", send(1, "1.5"))), 422, "UNPROCESSABLE_CONTENT");
        String first = id(created(path, giveBack("Late", send(1, "2"))));
        String second = id(created(path, giveBack("Late", send(1, "2"))));
        ok(call(app, "POST", RETURNS + "/" + first + "/post", admin, null));
        assertProblem(call(app, "POST", RETURNS + "/" + second + "/post", admin, null), 422,
                "UNPROCESSABLE_CONTENT");
        assertThat(json(ok(get(app, RETURNS + "/" + second, admin))).get("status").asString()).isEqualTo("DRAFT");
        ok(call(app, "POST", RETURNS + "/" + second + "/cancel", admin, null));
        assertProblem(call(app, "POST", RETURNS + "/" + second + "/post", admin, null), 409, "CONFLICT");
        assertStock(saw, "4", "0");
        assertThat(receiptDocuments()).isEqualTo(1);
    }

    @Test
    void postingTheSameReturnAtOnceReceivesTheStockOnce() throws Exception {
        String order = confirmed(line(hammer, pcs, "12"));
        dispatched(order, send(1, "12"));
        String back = id(created(ORDERS + "/" + order + "/returns", giveBack("Too many", send(1, "12"))));
        List<Callable<String>> posts = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            posts.add(() -> {
                HttpResponse<String> response = call(app, "POST", RETURNS + "/" + back + "/post", admin, null);
                return response.statusCode() + " " + json(response).get("stockDocumentId").asString();
            });
        }
        List<String> answers = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(6)) {
            for (Future<String> answer : pool.invokeAll(posts)) {
                answers.add(answer.get());
            }
        }
        assertThat(answers).hasSize(6).allMatch(answer -> answer.equals(answers.get(0)))
                .allMatch(answer -> answer.startsWith("200 "));
        assertThat(receiptDocuments()).isEqualTo(1);
        assertStock(hammer, "30", "0");
    }

    @Test
    void permissionsAndOtherOrganizationsAreEnforced() throws Exception {
        String order = confirmed(line(hammer, pcs, "4"));
        dispatched(order, send(1, "4"));
        String back = id(created(ORDERS + "/" + order + "/returns", giveBack("Damaged", send(1, "4"))));
        UUID other = UUID.randomUUID();
        jdbc.sql("insert into organizations values (:id, :code, 'Other', true, now(), now())")
                .param("id", other).param("code", "other-" + other.toString().substring(0, 8)).update();
        String stranger = user(other, "sales.order.read", "sales.return.manage");
        assertProblem(get(app, RETURNS + "/" + back, stranger), 404, "NOT_FOUND");
        assertProblem(call(app, "POST", RETURNS + "/" + back + "/post", stranger, null), 404, "NOT_FOUND");
        assertProblem(call(app, "POST", ORDERS + "/" + order + "/returns", stranger, giveBack("x", send(1, "1"))),
                404, "NOT_FOUND");
        assertThat(json(ok(get(app, RETURNS, stranger))).get("totalItems").asLong()).isZero();

        String reader = user(null, "sales.order.read");
        assertThat(json(ok(get(app, RETURNS + "/" + back, reader))).get("number").asString()).isEqualTo("RT-00001");
        assertThat(call(app, "POST", RETURNS + "/" + back + "/post", reader, null).statusCode()).isEqualTo(403);
        String dispatcher = user(null, "sales.order.read", "sales.dispatch.manage");
        assertThat(call(app, "POST", RETURNS + "/" + back + "/post", dispatcher, null).statusCode()).isEqualTo(403);
        String clerk = user(null, "sales.order.read", "sales.return.manage");
        ok(call(app, "POST", RETURNS + "/" + back + "/post", clerk, null));
        assertStock(hammer, "30", "0");

        ok(call(app, "POST", "/api/v1/platform/modules/medusa-sales/deactivate", admin, null));
        try {
            assertProblem(get(app, RETURNS, admin), 403, "MODULE_INACTIVE");
        } finally {
            ok(call(app, "POST", "/api/v1/platform/modules/medusa-sales/activate", admin, null));
        }
    }

    private String confirmed(Map<?, ?>... lines) throws Exception {
        String id = id(created(ORDERS, order(Map.of(), lines)));
        ok(call(app, "POST", ORDERS + "/" + id + "/confirm", admin, null));
        return id;
    }

    private static Map<String, Object> dispatch(String carrierReference, Map<?, ?>... lines) {
        Map<String, Object> dispatch = new HashMap<>();
        dispatch.put("carrierReference", carrierReference);
        dispatch.put("lines", List.of(lines));
        return dispatch;
    }

    private static Map<String, Object> send(int orderLine, String quantity) {
        return Map.of("orderLine", orderLine, "quantity", new BigDecimal(quantity));
    }

    private void assertStock(String product, String onHand, String reserved) throws Exception {
        JsonNode found = json(ok(get(app, "/api/v1/sales/availability?warehouseId=" + warehouse + "&productId="
                + product, admin))).get(0);
        assertThat(found.get("onHand").decimalValue()).as("on hand").isEqualByComparingTo(onHand);
        assertThat(found.get("reserved").decimalValue()).as("reserved").isEqualByComparingTo(reserved);
    }

    private String dispatched(String order, Map<?, ?>... lines) throws Exception {
        String id = id(created(ORDERS + "/" + order + "/dispatches", dispatch(null, lines)));
        ok(call(app, "POST", DISPATCHES + "/" + id + "/post", admin, null));
        return id;
    }

    private static Map<String, Object> giveBack(String reason, Map<?, ?>... lines) {
        Map<String, Object> request = new HashMap<>();
        request.put("reason", reason);
        request.put("customerReference", "RMA-1");
        request.put("lines", List.of(lines));
        return request;
    }

    private static long receiptDocuments() {
        return jdbc.sql("select count(*) from inventory_stock_documents where type = 'RECEIPT' and reference like 'RT-%'")
                .query(Long.class).single();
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
