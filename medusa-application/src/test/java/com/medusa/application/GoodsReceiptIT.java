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

/** Goods receipts of purchase orders: partial receipts and stock posted exactly once (V2 Phase 7, Step 4). */
@Testcontainers(disabledWithoutDocker = true)
class GoodsReceiptIT {

    private static final String REQUISITIONS = "/api/v1/procurement/requisitions";
    private static final String ORDERS = "/api/v1/procurement/purchase-orders";
    private static final String READ = "procurement.order.read";
    private static final String APPROVE = "procurement.order.approve";
    private static final String MANAGE = "procurement.order.manage";
    private static final String RECEIPTS = "/api/v1/procurement/goods-receipts";

    @Container
    static final PostgreSQLContainer POSTGRES = TestInstance.postgres();

    private static ConfigurableApplicationContext app;
    private static JdbcClient jdbc;
    private static String admin;
    private static String approver;
    private static UUID organization;

    private String pcs;
    private String box;
    private String hammer;
    private String saw;
    private String main;
    private String acme;

    @BeforeAll
    static void start() throws Exception {
        app = TestInstance.startDevelopment(POSTGRES, "acme");
        jdbc = app.getBean(JdbcClient.class);
        admin = token(app);
        for (String module : List.of("medusa-warehouse", "medusa-inventory", "medusa-supplier")) {
            assertProblem(call(app, "POST", "/api/v1/platform/modules/medusa-procurement/activate", admin, null),
                    409, "MODULE_DEPENDENCIES_INACTIVE");
            assertThat(call(app, "POST", "/api/v1/platform/modules/" + module + "/activate", admin, null)
                    .statusCode()).isEqualTo(200);
        }
        assertThat(call(app, "POST", "/api/v1/platform/modules/medusa-procurement/activate", admin, null)
                .statusCode()).isEqualTo(200);
        organization = jdbc.sql("""
                select o.organization_id from users u join user_organizations o on o.user_id = u.id
                where u.username = 'admin'""").query(UUID.class).single();
        approver = user(null, READ, APPROVE);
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
                update procurement_requisitions set purchase_order_id = null""").update();
        jdbc.sql("""
                truncate procurement_goods_receipt_lines, procurement_goods_receipts, procurement_purchase_order_lines, procurement_purchase_orders, procurement_requisition_lines,
                    procurement_requisitions, procurement_number_sequences, supplier_products, supplier_suppliers,
                    supplier_categories, inventory_stock_commands, inventory_stock_movements,
                    inventory_stock_balances, inventory_stock_reservations, inventory_stock_hold_changes, inventory_stock_holds, inventory_stock_document_lines, inventory_stock_documents,
                    inventory_product_units, inventory_products, inventory_categories, inventory_units,
                    warehouse_warehouses, audit_events""").update();
        pcs = id(created("/api/v1/inventory/units", Map.of("code", "PCS", "name", "Piece", "decimalPlaces", 0)));
        box = id(created("/api/v1/inventory/units", Map.of("code", "BOX", "name", "Box", "decimalPlaces", 0)));
        hammer = id(created("/api/v1/inventory/products", Map.of("code", "HAM", "name", "Hammer", "baseUnitId", pcs,
                "units", List.of(Map.of("unitId", box, "factor", 12)))));
        saw = id(created("/api/v1/inventory/products", Map.of("code", "SAW", "name", "Saw", "baseUnitId", pcs)));
        main = id(created("/api/v1/warehouse/warehouses", Map.of("code", "MAIN", "name", "Main warehouse")));
        acme = id(created("/api/v1/supplier/suppliers", Map.of("code", "ACME", "name", "Acme Tools")));
    }

    @Test
    void partialReceiptsAddUpUntilTheOrderIsReceived() throws Exception {
        String order = orderedOrder(List.of(priced(hammer, box, "3", "40"), priced(saw, pcs, "5", "10")));
        JsonNode first = json(created(ORDERS + "/" + order + "/receipts", Map.of("deliveryNote", "DN-1",
                "lines", List.of(received(1, "2"), received(2, "5")))));
        String firstId = first.get("id").asString();
        assertThat(first.get("number").asString()).isEqualTo("GR-00001");
        assertThat(first.get("status").asString()).isEqualTo("DRAFT");
        assertThat(first.get("supplier").get("code").asString()).isEqualTo("ACME");
        assertThat(first.get("lines").get(0).get("unit").get("code").asString()).isEqualTo("BOX");
        assertThat(onHand()).isEmpty();

        JsonNode posted = json(ok(call(app, "POST", RECEIPTS + "/" + firstId + "/post", admin, null)));
        assertThat(posted.get("status").asString()).isEqualTo("POSTED");
        assertThat(posted.get("stockDocumentId").isNull()).isFalse();
        assertThat(posted.get("lines").get(0).get("received").decimalValue()).isEqualByComparingTo("2");
        assertThat(onHand()).containsExactlyInAnyOrderEntriesOf(Map.of("HAM", "24",
                "SAW", "5"));
        JsonNode partly = json(ok(get(app, ORDERS + "/" + order, admin)));
        assertThat(partly.get("status").asString()).isEqualTo("PARTLY_RECEIVED");
        assertThat(partly.get("lines").get(0).get("receivedQuantity").decimalValue()).isEqualByComparingTo("2");
        assertProblem(call(app, "POST", ORDERS + "/" + order + "/cancel", admin, null), 409, "CONFLICT");

        JsonNode again = json(ok(call(app, "POST", RECEIPTS + "/" + firstId + "/post", admin, null)));
        assertThat(again.get("stockDocumentId").asString()).isEqualTo(posted.get("stockDocumentId").asString());
        // The stock document belongs to the receipt: Inventory will not reverse it.
        assertProblem(TestApi.reverseStock(app, admin, posted.get("stockDocumentId").asString()), 409, "CONFLICT");
        assertThat(onHand()).containsEntry("HAM", "24");
        assertProblem(call(app, "PUT", RECEIPTS + "/" + firstId, admin, Map.of("lines", List.of(received(1, "1")))),
                409, "CONFLICT");
        assertProblem(call(app, "POST", RECEIPTS + "/" + firstId + "/cancel", admin, null), 409, "CONFLICT");

        HttpResponse<String> tooMuch = call(app, "POST", ORDERS + "/" + order + "/receipts", admin,
                Map.of("lines", List.of(received(1, "2"))));
        assertProblem(tooMuch, 422, "UNPROCESSABLE_CONTENT");
        assertThat(tooMuch.body()).contains("Order line 1: at most 1 more can be received.");
        assertThat(refusal(ORDERS + "/" + order + "/receipts", Map.of("lines", List.of(received(2, "1")))))
                .contains("Order line 2: at most 0 more can be received.");
        assertThat(refusal(ORDERS + "/" + order + "/receipts", Map.of("lines", List.of(received(3, "1")))))
                .contains("has no line 3.");
        assertThat(refusal(ORDERS + "/" + order + "/receipts", Map.of("lines",
                List.of(received(1, "1"), received(1, "1"))))).contains("Order line 1 is listed twice.");
        assertThat(refusal(ORDERS + "/" + order + "/receipts", Map.of("lines", List.of(received(1, "0.5")))))
                .contains("may have at most 0 decimals");

        String second = id(created(ORDERS + "/" + order + "/receipts", Map.of("lines", List.of(received(1, "1")))));
        String third = id(created(ORDERS + "/" + order + "/receipts", Map.of("lines", List.of(received(1, "1")))));
        assertThat(status(ok(call(app, "POST", RECEIPTS + "/" + second + "/post", admin, null)))).isEqualTo("POSTED");
        HttpResponse<String> late = call(app, "POST", RECEIPTS + "/" + third + "/post", admin, null);
        assertProblem(late, 409, "CONFLICT");
        assertThat(late.body()).contains("only for an order sent to the supplier");
        assertThat(status(ok(call(app, "POST", RECEIPTS + "/" + third + "/cancel", admin, null)))).isEqualTo("CANCELLED");

        assertThat(json(ok(get(app, ORDERS + "/" + order, admin))).get("status").asString()).isEqualTo("RECEIVED");
        assertThat(onHand()).containsEntry("HAM", "36");
        assertThat(stockDocuments()).isEqualTo(2);
        assertThat(items(RECEIPTS + "?purchaseOrderId=" + order)).containsExactly("GR-00003", "GR-00002", "GR-00001");
        assertThat(items(RECEIPTS + "?status=POSTED&search=dn-1")).containsExactly("GR-00001");
        assertThat(jdbc.sql("select reference from inventory_stock_documents order by reference")
                .query(String.class).list()).containsExactly("GR-00001", "GR-00002");
    }

    @Test
    void simultaneousPostsOfOneReceiptGiveOneStockDocument() throws Exception {
        String order = orderedOrder(List.of(priced(saw, pcs, "10", "10")));
        String receipt = id(created(ORDERS + "/" + order + "/receipts", Map.of("lines", List.of(received(1, "4")))));
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Future<HttpResponse<String>>> posts = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                Callable<HttpResponse<String>> post = () -> call(app, "POST", RECEIPTS + "/" + receipt + "/post",
                        admin, null);
                posts.add(pool.submit(post));
            }
            List<String> documents = new ArrayList<>();
            for (Future<HttpResponse<String>> post : posts) {
                documents.add(json(ok(post.get())).get("stockDocumentId").asString());
            }
            assertThat(documents).containsOnly(documents.get(0));
        } finally {
            pool.shutdownNow();
        }
        assertThat(stockDocuments()).isEqualTo(1);
        assertThat(onHand()).containsExactlyEntriesOf(Map.of("SAW", "4"));
        assertThat(json(ok(get(app, ORDERS + "/" + order, admin))).get("lines").get(0).get("receivedQuantity")
                .decimalValue()).isEqualByComparingTo("4");
        assertThat(jdbc.sql("select count(*) from audit_events where action = 'procurement.receipt.posted'")
                .query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void aRefusedPostKeepsNothingAndCanBeTriedAgain() throws Exception {
        String order = orderedOrder(List.of(priced(saw, pcs, "10", "10")));
        String receipt = id(created(ORDERS + "/" + order + "/receipts", Map.of("lines", List.of(received(1, "10")))));
        ok(call(app, "POST", "/api/v1/warehouse/warehouses/" + main + "/deactivate", admin, null));
        refusal(RECEIPTS + "/" + receipt + "/post", null);
        assertThat(status(ok(get(app, RECEIPTS + "/" + receipt, admin)))).isEqualTo("DRAFT");
        assertThat(json(ok(get(app, ORDERS + "/" + order, admin))).get("status").asString()).isEqualTo("ORDERED");
        assertThat(stockDocuments()).isZero();
        assertThat(jdbc.sql("select count(*) from inventory_stock_commands").query(Long.class).single()).isZero();
        assertThat(jdbc.sql("select count(*) from audit_events where action = 'procurement.receipt.posted'")
                .query(Long.class).single()).isZero();

        ok(call(app, "POST", "/api/v1/warehouse/warehouses/" + main + "/activate", admin, null));
        assertThat(status(ok(call(app, "POST", RECEIPTS + "/" + receipt + "/post", admin, null)))).isEqualTo("POSTED");
        assertThat(json(ok(get(app, ORDERS + "/" + order, admin))).get("status").asString()).isEqualTo("RECEIVED");
        assertThat(stockDocuments()).isEqualTo(1);
    }

    @Test
    void moreThanOrderedOnlyWithinTheAllowedPercentage() throws Exception {
        String order = orderedOrder(List.of(priced(saw, pcs, "10", "10")));
        assertThat(refusal(ORDERS + "/" + order + "/receipts", Map.of("lines", List.of(received(1, "11")))))
                .contains("at most 10 more can be received.");
        ok(call(app, "PUT", "/api/v1/platform/configurations/medusa-procurement", admin, Map.of("scope", "ORGANIZATION",
                "values", Map.of("procurement.receipts.overReceiptPercent", "10"))));
        try {
            String receipt = id(created(ORDERS + "/" + order + "/receipts", Map.of("lines", List.of(received(1, "11")))));
            ok(call(app, "POST", RECEIPTS + "/" + receipt + "/post", admin, null));
            assertThat(json(ok(get(app, ORDERS + "/" + order, admin))).get("status").asString()).isEqualTo("RECEIVED");
        } finally {
            ok(call(app, "PUT", "/api/v1/platform/configurations/medusa-procurement", admin, Map.of("scope",
                    "ORGANIZATION", "values", Map.of("procurement.receipts.overReceiptPercent", "0"))));
        }
    }

    @Test
    void onlyAllowedPeopleOfTheSameOrganizationReceive() throws Exception {
        String order = orderedOrder(List.of(priced(saw, pcs, "10", "10")));
        String draft = id(created(ORDERS, Map.of("supplierId", acme, "warehouseId", main,
                "lines", List.of(priced(saw, pcs, "1", "10")))));
        assertProblem(call(app, "POST", ORDERS + "/" + draft + "/receipts", admin,
                Map.of("lines", List.of(received(1, "1")))), 409, "CONFLICT");
        String receipt = id(created(ORDERS + "/" + order + "/receipts", Map.of("lines", List.of(received(1, "1")))));

        String reader = user(null, READ, MANAGE);
        assertThat(call(app, "POST", RECEIPTS + "/" + receipt + "/post", reader, null).statusCode()).isEqualTo(403);
        assertThat(call(app, "POST", ORDERS + "/" + order + "/receipts", reader,
                Map.of("lines", List.of(received(1, "1")))).statusCode()).isEqualTo(403);
        String stranger = user(otherOrganization(), READ, "procurement.receipt.post");
        assertProblem(get(app, RECEIPTS + "/" + receipt, stranger), 404, "NOT_FOUND");
        assertProblem(call(app, "POST", RECEIPTS + "/" + receipt + "/post", stranger, null), 404, "NOT_FOUND");
        assertProblem(call(app, "POST", ORDERS + "/" + order + "/receipts", stranger,
                Map.of("lines", List.of(received(1, "1")))), 404, "NOT_FOUND");
        assertThat(json(ok(get(app, RECEIPTS, stranger))).get("totalItems").asLong()).isZero();
        assertThat(stockDocuments()).isZero();
    }

    /** An order sent to the supplier: created and submitted by the admin, approved by someone else. */
    private String orderedOrder(List<Map<String, Object>> lines) throws Exception {
        String id = id(created(ORDERS, Map.of("supplierId", acme, "warehouseId", main, "lines", lines)));
        ok(call(app, "POST", ORDERS + "/" + id + "/submit", admin, null));
        ok(call(app, "POST", ORDERS + "/" + id + "/approve", approver, null));
        ok(call(app, "POST", ORDERS + "/" + id + "/order", admin, null));
        return id;
    }

    private static Map<String, Object> received(int orderLine, String quantity) {
        return Map.of("orderLine", orderLine, "quantity", quantity);
    }

    /** Base quantities on hand by product code, without trailing zeros. */
    private static Map<String, String> onHand() throws Exception {
        Map<String, String> found = new HashMap<>();
        json(ok(get(app, "/api/v1/inventory/balances", admin))).get("items").valueStream()
                .filter(item -> item.get("onHand").decimalValue().signum() != 0)
                .forEach(item -> found.put(item.get("product").get("code").asString(),
                        item.get("onHand").decimalValue().stripTrailingZeros().toPlainString()));
        return found;
    }

    private static long stockDocuments() {
        return jdbc.sql("select count(*) from inventory_stock_documents").query(Long.class).single();
    }

    private static Map<String, Object> line(String product, String unit, String quantity) {
        return Map.of("productId", product, "unitId", unit, "quantity", quantity);
    }

    private static Map<String, Object> priced(String product, String unit, String quantity, String price) {
        return Map.of("productId", product, "unitId", unit, "quantity", quantity, "unitPrice", price);
    }

    private static String status(HttpResponse<String> response) {
        return json(response).get("status").asString();
    }

    private static String refusal(String path, Map<String, Object> body) throws Exception {
        return refusal(path, body, admin);
    }

    private static String refusal(String path, Map<String, Object> body, String token) throws Exception {
        HttpResponse<String> response = call(app, "POST", path, token, body);
        assertProblem(response, 422, "UNPROCESSABLE_CONTENT");
        return response.body();
    }

    private static List<String> items(String path) throws Exception {
        return json(ok(get(app, path, admin))).get("items").valueStream()
                .map(item -> item.get("number").asString()).toList();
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
