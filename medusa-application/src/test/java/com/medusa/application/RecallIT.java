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
import java.time.LocalDate;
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
import tools.jackson.databind.json.JsonMapper;

/** Recalls: a product's free stock blocked and its customers listed (V2 Phase 9, Step 4). */
@Testcontainers(disabledWithoutDocker = true)
class RecallIT {

    private static final String ORDERS = "/api/v1/sales/orders";
    private static final String INVENTORY = "/api/v1/inventory/";
    private static final String RECALLS = "/api/v1/quality/recalls";

    @Container
    static final PostgreSQLContainer POSTGRES = TestInstance.postgres();

    private static ConfigurableApplicationContext app;
    private static JdbcClient jdbc;
    private static String admin;

    private String main;
    private String east;
    private String pcs;
    private String hammer;
    private String saw;
    private String shop;

    @BeforeAll
    static void start() throws Exception {
        app = TestInstance.startDevelopment(POSTGRES, "acme");
        jdbc = app.getBean(JdbcClient.class);
        admin = token(app);
        for (String module : List.of("medusa-warehouse", "medusa-inventory", "medusa-sales", "medusa-quality")) {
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
                truncate quality_recall_stock, quality_recalls, quality_number_sequences,
                    sales_return_lines, sales_returns, sales_dispatch_lines, sales_dispatches, sales_order_lines,
                    sales_orders, sales_number_sequences, sales_customer_contacts, sales_customer_addresses,
                    sales_customers, inventory_stock_commands, inventory_stock_movements, inventory_stock_balances,
                    inventory_stock_reservations, inventory_stock_hold_changes, inventory_stock_holds,
                    inventory_stock_document_lines, inventory_stock_documents, inventory_product_units,
                    inventory_products, inventory_categories, inventory_units, warehouse_warehouses""").update();
        main = id(created("/api/v1/warehouse/warehouses", Map.of("code", "MAIN", "name", "Main")));
        east = id(created("/api/v1/warehouse/warehouses", Map.of("code", "EAST", "name", "East")));
        pcs = id(created(INVENTORY + "units", Map.of("code", "PCS", "name", "Piece", "decimalPlaces", 0)));
        hammer = id(created(INVENTORY + "products", Map.of("code", "HAM", "name", "Hammer", "baseUnitId", pcs)));
        saw = id(created(INVENTORY + "products", Map.of("code", "SAW", "name", "Saw", "baseUnitId", pcs)));
        shop = id(created("/api/v1/sales/customers", Map.of("code", "SHOP", "name", "Shop", "addresses",
                List.of(Map.of("label", "Store", "line1", "1 Main Road", "city", "Mumbai", "country", "IN")))));
        receive(main, hammer, "30");
        receive(east, hammer, "10");
        receive(main, saw, "4");
    }

    @Test
    void aRecallBlocksFreeStockListsCustomersAndScrapsTheStockWhenClosed() throws Exception {
        String sent = order(hammer, "10");
        dispatch(sent, "10");
        order(hammer, "5");
        assertStock(main, hammer, "20", "5", "0", "15");

        JsonNode recall = json(created(RECALLS, recall(hammer, today().minusDays(1), today().plusDays(1),
                main, east)));
        String id = recall.get("id").asString();
        assertThat(recall.get("number").asString()).isEqualTo("RC-00001");
        assertThat(recall.get("status").asString()).isEqualTo("OPEN");
        assertThat(recall.get("unit").get("code").asString()).isEqualTo("PCS");
        assertThat(recall.get("stock").valueStream().map(row -> row.get("warehouse").get("code").asString() + " "
                + row.get("blocked").decimalValue().stripTrailingZeros().toPlainString()))
                .containsExactlyInAnyOrder("MAIN 15", "EAST 10");
        assertThat(recall.get("salesActive").asBoolean()).isTrue();
        assertThat(recall.get("dispatches")).singleElement().satisfies(dispatch -> {
            assertThat(dispatch.get("customerCode").asString()).isEqualTo("SHOP");
            assertThat(dispatch.get("dispatchNumber").asString()).isEqualTo("DN-00001");
            assertThat(dispatch.get("quantity").decimalValue()).isEqualByComparingTo("10");
        });
        assertStock(main, hammer, "20", "5", "15", "0");
        assertStock(east, hammer, "10", "0", "10", "0");
        assertStock(main, saw, "4", "0", "0", "4");

        JsonNode list = json(ok(get(app, RECALLS + "?status=OPEN&productId=" + hammer, admin)));
        assertThat(list.get("totalItems").asLong()).isOne();
        assertThat(list.get("items").get(0).get("blocked").decimalValue()).isEqualByComparingTo("25");

        assertProblem(call(app, "POST", RECALLS + "/" + id + "/close", admin, Map.of("resolution", "SCRAP")), 422,
                "UNPROCESSABLE_CONTENT");
        JsonNode closed = json(ok(call(app, "POST", RECALLS + "/" + id + "/close", admin,
                Map.of("resolution", "SCRAP", "note", "Handles crack"))));
        assertThat(closed.get("status").asString()).isEqualTo("CLOSED");
        assertThat(closed.get("resolution").asString()).isEqualTo("SCRAP");
        assertStock(main, hammer, "5", "5", "0", "0");
        // A warehouse with nothing left is not listed.
        assertThat(json(ok(get(app, INVENTORY + "balances?warehouseId=" + east + "&productId=" + hammer, admin)))
                .get("totalItems").asLong()).isZero();
        JsonNode again = json(ok(call(app, "POST", RECALLS + "/" + id + "/close", admin,
                Map.of("resolution", "RELEASE"))));
        assertThat(again.get("resolution").asString()).isEqualTo("SCRAP");
        assertThat(jdbc.sql("""
                select count(*) from inventory_stock_documents
                where type = 'ISSUE' and reference = 'RC-00001' and made_by_module""").query(Long.class).single())
                .isEqualTo(2);
        assertThat(json(ok(get(app, INVENTORY + "reconciliation", admin))).get("totalDiscrepancies").asLong())
                .isZero();
    }

    @Test
    void releasingGivesTheStockBackAndDatesChooseTheCustomers() throws Exception {
        dispatch(order(hammer, "4"), "4");
        JsonNode recall = json(created(RECALLS, recall(hammer, today().minusDays(30), today().minusDays(2), main)));
        assertThat(recall.get("dispatches")).isEmpty();
        assertStock(main, hammer, "26", "0", "26", "0");
        JsonNode released = json(ok(call(app, "POST", RECALLS + "/" + recall.get("id").asString() + "/close", admin,
                Map.of("resolution", "RELEASE"))));
        assertThat(released.get("stock").get(0).get("released").decimalValue()).isEqualByComparingTo("26");
        assertStock(main, hammer, "26", "0", "0", "26");

        // Without Sales, the stock is still blocked but no customers can be listed.
        ok(call(app, "POST", "/api/v1/platform/modules/medusa-sales/deactivate", admin, null));
        try {
            JsonNode blind = json(created(RECALLS, recall(hammer, today().minusDays(1), today().plusDays(1), main)));
            assertThat(blind.get("salesActive").asBoolean()).isFalse();
            assertThat(blind.get("dispatches")).isEmpty();
            assertStock(main, hammer, "26", "0", "26", "0");
        } finally {
            ok(call(app, "POST", "/api/v1/platform/modules/medusa-sales/activate", admin, null));
        }
    }

    @Test
    void badRecallsAreRefusedAndOnlyAllowedPeopleRecall() throws Exception {
        assertProblem(call(app, "POST", RECALLS, admin, recall(hammer, today(), today().minusDays(1), main)), 422,
                "UNPROCESSABLE_CONTENT");
        assertProblem(call(app, "POST", RECALLS, admin, recall(hammer, today(), today(), UUID.randomUUID().toString())),
                422, "UNPROCESSABLE_CONTENT");
        assertProblem(call(app, "POST", RECALLS, admin, recall(UUID.randomUUID().toString(), today(), today(), main)),
                422, "UNPROCESSABLE_CONTENT");
        assertProblem(call(app, "POST", RECALLS, admin, Map.of("productId", hammer)), 400, "VALIDATION_FAILED");
        assertThat(jdbc.sql("select count(*) from quality_recalls").query(Long.class).single()).isZero();

        String reader = user(null, "quality.inspection.read");
        assertThat(call(app, "POST", RECALLS, reader, recall(hammer, today(), today(), main)).statusCode())
                .isEqualTo(403);
        String recaller = user(null, "quality.inspection.read", "quality.recall.manage");
        String id = id(ok(call(app, "POST", RECALLS, recaller, recall(hammer, today(), today(), main)), 201));
        assertThat(json(ok(get(app, RECALLS + "/" + id, reader))).get("number").asString()).isEqualTo("RC-00001");
        assertThat(call(app, "POST", RECALLS + "/" + id + "/close", reader, Map.of("resolution", "RELEASE"))
                .statusCode()).isEqualTo(403);

        UUID other = UUID.randomUUID();
        jdbc.sql("insert into organizations values (:id, :code, 'Other', true, now(), now())")
                .param("id", other).param("code", "other-" + other.toString().substring(0, 8)).update();
        String stranger = user(other, "quality.inspection.read", "quality.recall.manage");
        assertProblem(get(app, RECALLS + "/" + id, stranger), 404, "NOT_FOUND");
        assertProblem(call(app, "POST", RECALLS + "/" + id + "/close", stranger, Map.of("resolution", "RELEASE")),
                404, "NOT_FOUND");
        assertProblem(call(app, "POST", RECALLS, stranger, recall(hammer, today(), today(), main)), 422,
                "UNPROCESSABLE_CONTENT");
        assertThat(json(ok(get(app, RECALLS, stranger))).get("totalItems").asLong()).isZero();
        assertStock(main, hammer, "30", "0", "30", "0");
    }

    private Map<String, Object> recall(String product, LocalDate from, LocalDate to, String... warehouses) {
        return Map.of("productId", product, "dispatchedFrom", from.toString(), "dispatchedTo", to.toString(),
                "reason", "Supplier warning", "warehouseIds", List.of(warehouses));
    }

    private static LocalDate today() {
        return LocalDate.now();
    }

    private String order(String product, String quantity) throws Exception {
        return order(product, quantity, true);
    }

    /** A sales order from MAIN; confirmed reserves its stock. */
    private String order(String product, String quantity, boolean confirmed) throws Exception {
        String id = id(created(ORDERS, Map.of("customerId", shop, "warehouseId", main, "lines",
                List.of(Map.of("productId", product, "unitId", pcs, "quantity", new BigDecimal(quantity))))));
        if (confirmed) {
            ok(call(app, "POST", ORDERS + "/" + id + "/confirm", admin, null));
        }
        return id;
    }

    private void dispatch(String order, String quantity) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("lines", List.of(Map.of("orderLine", 1, "quantity", new BigDecimal(quantity))));
        String dispatch = id(created(ORDERS + "/" + order + "/dispatches", body));
        ok(call(app, "POST", "/api/v1/sales/dispatches/" + dispatch + "/post", admin, null));
    }

    private void assertStock(String warehouse, String product, String onHand, String reserved, String blocked,
            String available) throws Exception {
        JsonNode level = json(ok(get(app, INVENTORY + "balances?warehouseId=" + warehouse + "&productId=" + product,
                admin))).get("items").get(0);
        assertThat(level.get("onHand").decimalValue()).as("on hand").isEqualByComparingTo(onHand);
        assertThat(level.get("reserved").decimalValue()).as("reserved").isEqualByComparingTo(reserved);
        assertThat(level.get("blocked").decimalValue()).as("blocked").isEqualByComparingTo(blocked);
        assertThat(level.get("available").decimalValue()).as("available").isEqualByComparingTo(available);
    }

    private void receive(String warehouse, String product, String quantity) throws Exception {
        Map<String, Object> body = Map.of("warehouseId", warehouse, "lines",
                List.of(Map.of("productId", product, "unitId", pcs, "quantity", quantity)));
        ok(TestApi.send(TestApi.request(app, INVENTORY + "receipts")
                .header("Authorization", "Bearer " + admin)
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .POST(HttpRequest.BodyPublishers.ofString(JsonMapper.builder().build().writeValueAsString(body)))), 201);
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
