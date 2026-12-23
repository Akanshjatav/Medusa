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
import java.sql.Connection;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;

/**
 * Goods receipt posting when something breaks half-way, and when many receipts of one order are posted
 * at once (V2 Phase 7, Step 6). A receipt and its stock are kept together or not at all.
 */
@Testcontainers(disabledWithoutDocker = true)
class ProcurementFailureIT {

    /**
     * The writes of a receipt post, in the order they happen: Inventory's stock posting, then the order
     * and the receipt. "commit" breaks when the transaction commits, after every write succeeded.
     */
    private static final List<String> POINTS = List.of(
            "update on procurement_purchase_orders", "insert on inventory_stock_commands",
            "insert on inventory_stock_documents", "insert on inventory_stock_document_lines",
            "insert on inventory_stock_movements", "update on inventory_stock_balances",
            "update on inventory_stock_commands", "update on procurement_purchase_order_lines",
            "update on procurement_goods_receipts", "insert on audit_events",
            "commit on procurement_goods_receipts");

    private static final List<String> TABLES = List.of("inventory_stock_commands", "inventory_stock_documents",
            "inventory_stock_document_lines", "inventory_stock_movements", "inventory_stock_balances",
            "procurement_purchase_orders", "procurement_purchase_order_lines", "procurement_goods_receipts",
            "procurement_goods_receipt_lines", "audit_events");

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
        jdbc.sql("""
                create function test_fail() returns trigger language plpgsql as
                $$ begin raise exception 'injected failure'; end $$""").update();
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

    @AfterEach
    void nothingBrokenIsLeftBehind() {
        POINTS.forEach(ProcurementFailureIT::heal);
    }

    @Test
    void aFailureAtAnyWriteLeavesNoReceiptWithoutStockAndTheSamePostWorksLater() throws Exception {
        String order = orderedOrder(List.of(priced(saw, pcs, "100", "10")));
        int received = 0;
        for (String point : POINTS) {
            String receipt = id(created(ORDERS + "/" + order + "/receipts", Map.of("lines", List.of(received(1, "1")))));
            String before = snapshot();
            breakAt(point);
            HttpResponse<String> failed = call(app, "POST", RECEIPTS + "/" + receipt + "/post", admin, null);
            assertThat(failed.statusCode()).as(point + ": " + failed.body()).isEqualTo(500);
            assertThat(failed.body()).doesNotContain("injected").doesNotContain("procurement_")
                    .doesNotContain("inventory_");
            assertThat(snapshot()).as(point).isEqualTo(before);
            assertThat(status(ok(get(app, RECEIPTS + "/" + receipt, admin)))).as(point).isEqualTo("DRAFT");

            heal(point);
            JsonNode posted = json(ok(call(app, "POST", RECEIPTS + "/" + receipt + "/post", admin, null)));
            assertThat(posted.get("status").asString()).as(point).isEqualTo("POSTED");
            JsonNode again = json(ok(call(app, "POST", RECEIPTS + "/" + receipt + "/post", admin, null)));
            assertThat(again.get("stockDocumentId").asString()).isEqualTo(posted.get("stockDocumentId").asString());
            received++;
            assertThat(onHand()).as(point).containsExactlyEntriesOf(Map.of("SAW", String.valueOf(received)));
        }
        assertReceiptsMatchStock(order, received);
    }

    /** What the database sees when the application crashes or the network fails in the middle of a post. */
    @Test
    void aConnectionLostHalfWayLeavesNothingAndTheSamePostWorksLater() throws Exception {
        String order = orderedOrder(List.of(priced(saw, pcs, "10", "10")));
        ok(call(app, "POST", RECEIPTS + "/" + id(created(ORDERS + "/" + order + "/receipts",
                Map.of("lines", List.of(received(1, "2"))))) + "/post", admin, null));
        String receipt = id(created(ORDERS + "/" + order + "/receipts", Map.of("lines", List.of(received(1, "3")))));
        String before = snapshot();
        try (Connection other = POSTGRES.createConnection("");
                Statement statement = other.createStatement();
                ExecutorService pool = Executors.newSingleThreadExecutor()) {
            other.setAutoCommit(false);
            statement.execute("select 1 from inventory_stock_balances for update");
            Future<HttpResponse<String>> answer = pool.submit(
                    () -> call(app, "POST", RECEIPTS + "/" + receipt + "/post", admin, null));
            // The receipt and the order are locked and the stock document is written; the totals are waiting.
            int session = waitingSession();
            jdbc.sql("select pg_terminate_backend(:pid)").param("pid", session).query(Boolean.class).single();
            assertThat(answer.get(30, TimeUnit.SECONDS).statusCode()).isEqualTo(500);
            other.rollback();
        }
        assertThat(snapshot()).isEqualTo(before);
        assertThat(status(ok(call(app, "POST", RECEIPTS + "/" + receipt + "/post", admin, null)))).isEqualTo("POSTED");
        assertThat(onHand()).containsExactlyEntriesOf(Map.of("SAW", "5"));
        assertReceiptsMatchStock(order, 5);
    }

    /** Drafts are checked against posted receipts only, so together they ask for more than ordered. */
    @Test
    void manyReceiptsPostedAtOnceNeverExceedTheOrder() throws Exception {
        String order = orderedOrder(List.of(priced(saw, pcs, "10", "10")));
        List<String> drafts = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            drafts.add(id(created(ORDERS + "/" + order + "/receipts", Map.of("lines", List.of(received(1, "2"))))));
        }
        List<Callable<HttpResponse<String>>> posts = new ArrayList<>();
        for (String receipt : drafts) {
            for (int twice = 0; twice < 2; twice++) {
                posts.add(() -> call(app, "POST", RECEIPTS + "/" + receipt + "/post", admin, null));
            }
        }
        java.util.Collections.shuffle(posts);
        List<Integer> statuses = new ArrayList<>();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            for (Future<HttpResponse<String>> answer : pool.invokeAll(posts)) {
                HttpResponse<String> response = answer.get(60, TimeUnit.SECONDS);
                assertThat(response.statusCode()).as(response.body()).isIn(200, 409, 422);
                statuses.add(response.statusCode());
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(jdbc.sql("select count(*) from procurement_goods_receipts where status = 'POSTED'")
                .query(Long.class).single()).isEqualTo(5);
        assertThat(onHand()).containsExactlyEntriesOf(Map.of("SAW", "10"));
        assertThat(json(ok(get(app, ORDERS + "/" + order, admin))).get("status").asString()).isEqualTo("RECEIVED");
        assertReceiptsMatchStock(order, 10);
        assertThat(statuses).contains(200);
    }

    /** Posted receipts, their stock documents, the order lines and stock on hand all agree. */
    private static void assertReceiptsMatchStock(String order, int expected) throws Exception {
        assertThat(jdbc.sql("""
                select count(*) from procurement_goods_receipts r
                where (r.status = 'POSTED') <> exists (
                    select 1 from inventory_stock_documents d where d.id = r.stock_document_id)""")
                .query(Long.class).single()).isZero();
        assertThat(jdbc.sql("select count(*) from inventory_stock_documents").query(Long.class).single())
                .isEqualTo(jdbc.sql("select count(*) from procurement_goods_receipts where status = 'POSTED'")
                        .query(Long.class).single());
        assertThat(jdbc.sql("""
                select coalesce(sum(l.quantity), 0) from procurement_goods_receipt_lines l
                join procurement_goods_receipts r on r.id = l.goods_receipt_id where r.status = 'POSTED'""")
                .query(java.math.BigDecimal.class).single()).isEqualByComparingTo(String.valueOf(expected));
        assertThat(json(ok(get(app, ORDERS + "/" + order, admin))).get("lines").get(0).get("receivedQuantity")
                .decimalValue()).isEqualByComparingTo(String.valueOf(expected));
        JsonNode report = json(ok(get(app, "/api/v1/inventory/reconciliation", admin)));
        assertThat(report.get("totalDiscrepancies").asInt()).as(report.toString()).isZero();
    }

    private static void breakAt(String point) {
        String table = point.substring(point.indexOf(" on ") + 4);
        jdbc.sql(point.startsWith("commit")
                ? "create constraint trigger test_fail after update on " + table
                        + " deferrable initially deferred for each row execute function test_fail()"
                : "create trigger test_fail before " + point + " for each row execute function test_fail()").update();
    }

    private static void heal(String point) {
        jdbc.sql("drop trigger if exists test_fail on " + point.substring(point.indexOf(" on ") + 4)).update();
    }

    private static String snapshot() {
        StringBuilder all = new StringBuilder();
        for (String table : TABLES) {
            all.append(jdbc.sql("select coalesce(string_agg(t::text, ';' order by t::text), '') from " + table + " t")
                    .query(String.class).single()).append('\n');
        }
        return all.toString();
    }

    /** The database session of the post that waits for a lock on the stock totals. */
    private static int waitingSession() throws InterruptedException {
        long end = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        while (System.nanoTime() < end) {
            Optional<Integer> pid = jdbc.sql("""
                    select pid from pg_stat_activity
                    where wait_event_type = 'Lock' and query like '%inventory_stock_balances%'""")
                    .query(Integer.class).optional();
            if (pid.isPresent()) {
                return pid.get();
            }
            Thread.sleep(50);
        }
        throw new AssertionError("No post waited for the stock totals.");
    }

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
