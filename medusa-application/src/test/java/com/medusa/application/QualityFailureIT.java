package com.medusa.application;

import static com.medusa.application.TestApi.call;
import static com.medusa.application.TestApi.get;
import static com.medusa.application.TestApi.json;
import static com.medusa.application.TestApi.token;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
import tools.jackson.databind.json.JsonMapper;

/**
 * Inspections and recalls when something breaks half-way, and when the same thing is done many
 * times at once (V2 Phase 9, Step 7). An inspection and the stock it holds are kept together or not
 * at all, and each decision changes stock once.
 */
@Testcontainers(disabledWithoutDocker = true)
class QualityFailureIT {

    /** The writes of a return post: Inventory's receipt, the order and the return, then the inspection and its hold. */
    private static final List<String> RETURN_POINTS = List.of(
            "insert on inventory_stock_commands", "insert on inventory_stock_documents",
            "insert on inventory_stock_movements", "update on inventory_stock_balances",
            "update on sales_returns", "insert on quality_number_sequences", "insert on quality_inspections",
            "insert on quality_inspection_lines", "insert on inventory_stock_holds",
            "insert on inventory_stock_hold_changes", "commit on sales_returns");

    /** The writes of a decision that releases, blocks and scraps at once. */
    private static final List<String> DECISION_POINTS = List.of(
            "insert on inventory_stock_holds", "insert on quality_decision_requests",
            "insert on inventory_stock_commands", "insert on inventory_stock_documents",
            "insert on inventory_stock_movements", "update on inventory_stock_balances",
            "update on inventory_stock_holds", "insert on inventory_stock_hold_changes",
            "insert on quality_inspection_decisions", "update on quality_inspection_lines",
            "insert on audit_events", "commit on quality_inspection_lines");

    private static final List<String> TABLES = List.of("inventory_stock_commands", "inventory_stock_documents",
            "inventory_stock_document_lines", "inventory_stock_movements", "inventory_stock_balances",
            "inventory_stock_holds", "inventory_stock_hold_changes", "sales_order_lines", "sales_returns",
            "quality_inspections", "quality_inspection_lines", "quality_inspection_decisions",
            "quality_decision_requests", "quality_recalls", "quality_recall_stock", "audit_events");

    private static final String ORDERS = "/api/v1/sales/orders";
    private static final String RETURNS = "/api/v1/sales/returns";
    private static final String INSPECTIONS = "/api/v1/quality/inspections";
    private static final String RECALLS = "/api/v1/quality/recalls";
    private static final String INVENTORY = "/api/v1/inventory/";

    @Container
    static final PostgreSQLContainer POSTGRES = TestInstance.postgres();

    private static ConfigurableApplicationContext app;
    private static JdbcClient jdbc;
    private static String admin;

    private String warehouse;
    private String pcs;
    private String hammer;
    private String shop;

    @BeforeAll
    static void start() throws Exception {
        app = TestInstance.startDevelopment(POSTGRES, "acme");
        jdbc = app.getBean(JdbcClient.class);
        admin = token(app);
        for (String module : List.of("medusa-warehouse", "medusa-inventory", "medusa-sales", "medusa-quality")) {
            ok(call(app, "POST", "/api/v1/platform/modules/" + module + "/activate", admin, null));
        }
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
    void data() throws Exception {
        jdbc.sql("""
                truncate quality_recall_stock, quality_recalls, quality_decision_requests,
                    quality_inspection_decisions, quality_inspection_lines, quality_inspections,
                    quality_number_sequences, sales_return_lines, sales_returns, sales_dispatch_lines,
                    sales_dispatches, sales_order_lines, sales_orders, sales_number_sequences,
                    sales_customer_contacts, sales_customer_addresses, sales_customers, inventory_stock_commands,
                    inventory_stock_movements, inventory_stock_balances, inventory_stock_reservations,
                    inventory_stock_hold_changes, inventory_stock_holds, inventory_stock_document_lines,
                    inventory_stock_documents, inventory_product_units, inventory_products, inventory_categories,
                    inventory_units, warehouse_warehouses, audit_events""").update();
        warehouse = id(created("/api/v1/warehouse/warehouses", Map.of("code", "MAIN", "name", "Main")));
        pcs = id(created(INVENTORY + "units", Map.of("code", "PCS", "name", "Piece", "decimalPlaces", 0)));
        hammer = id(created(INVENTORY + "products", Map.of("code", "HAM", "name", "Hammer", "baseUnitId", pcs)));
        shop = id(created("/api/v1/sales/customers", Map.of("code", "SHOP", "name", "Shop", "addresses",
                List.of(Map.of("label", "Store", "line1", "1 Main Road", "city", "Mumbai", "country", "IN")))));
        receive("100");
    }

    @AfterEach
    void nothingBrokenIsLeftBehind() {
        RETURN_POINTS.forEach(QualityFailureIT::heal);
        DECISION_POINTS.forEach(QualityFailureIT::heal);
    }

    @Test
    void aFailureAtAnyWriteOfAReturnLeavesNoInspectionAndTheSamePostWorksLater() throws Exception {
        String order = dispatched("40");
        int back = 0;
        for (String point : RETURN_POINTS) {
            String giveBack = id(created(ORDERS + "/" + order + "/returns", Map.of("reason", "Damaged", "lines",
                    List.of(Map.of("orderLine", 1, "quantity", BigDecimal.ONE)))));
            String before = snapshot();
            breakAt(point);
            HttpResponse<String> failed = call(app, "POST", RETURNS + "/" + giveBack + "/post", admin, null);
            assertThat(failed.statusCode()).as(point + ": " + failed.body()).isEqualTo(500);
            assertThat(failed.body()).doesNotContain("injected").doesNotContain("quality_");
            assertThat(snapshot()).as(point).isEqualTo(before);

            heal(point);
            ok(call(app, "POST", RETURNS + "/" + giveBack + "/post", admin, null));
            ok(call(app, "POST", RETURNS + "/" + giveBack + "/post", admin, null));
            back++;
            assertThat(jdbc.sql("select count(*) from quality_inspections").query(Long.class).single()).as(point)
                    .isEqualTo(back);
            assertStock(60 + back, back, 0, 60);
        }
        assertEverythingAgrees();
    }

    @Test
    void aFailureAtAnyWriteOfADecisionChangesNothingAndTheSameDecisionWorksLater() throws Exception {
        String order = dispatched("40");
        String giveBack = id(created(ORDERS + "/" + order + "/returns", Map.of("reason", "Damaged", "lines",
                List.of(Map.of("orderLine", 1, "quantity", new BigDecimal("36"))))));
        ok(call(app, "POST", RETURNS + "/" + giveBack + "/post", admin, null));
        String inspection = json(ok(get(app, INSPECTIONS, admin))).get("items").get(0).get("id").asString();
        String line = json(ok(get(app, INSPECTIONS + "/" + inspection, admin))).get("lines").get(0).get("id")
                .asString();
        Map<String, Object> each = decisions("Cracked", decision(line, "RELEASE"), decision(line, "BLOCK"),
                decision(line, "SCRAP"));
        int done = 0;
        for (String point : DECISION_POINTS) {
            String key = UUID.randomUUID().toString();
            String before = snapshot();
            breakAt(point);
            HttpResponse<String> failed = decide(inspection, key, each);
            assertThat(failed.statusCode()).as(point + ": " + failed.body()).isEqualTo(500);
            assertThat(failed.body()).doesNotContain("injected").doesNotContain("quality_");
            assertThat(snapshot()).as(point).isEqualTo(before);

            heal(point);
            JsonNode decided = json(ok(decide(inspection, key, each)));
            assertThat(json(ok(decide(inspection, key, each))).get("decisions")).hasSize(decided.get("decisions").size());
            done++;
            // Each round: one released, one blocked, one scrapped out of the 36 waiting.
            assertStock(96 - done, 36 - 3 * done, done, 60 + done);
        }
        assertThat(jdbc.sql("select count(*) from inventory_stock_documents where type = 'ISSUE' and made_by_module")
                .query(Long.class).single()).isEqualTo(1 + done);
        assertEverythingAgrees();
    }

    /** Releases and scraps sent together for one recall: one of them closes it, once. */
    @Test
    void aRecallClosedManyTimesAtOnceIsClosedOnce() throws Exception {
        LocalDate today = LocalDate.now();
        JsonNode recall = json(created(RECALLS, Map.of("productId", hammer, "dispatchedFrom", today.minusDays(7)
                .toString(), "dispatchedTo", today.toString(), "reason", "Supplier warning",
                "warehouseIds", List.of(warehouse))));
        String id = recall.get("id").asString();
        assertStock(100, 0, 100, 0);
        List<Callable<HttpResponse<String>>> closes = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            Map<String, Object> body = i % 2 == 0 ? Map.of("resolution", "RELEASE")
                    : Map.of("resolution", "SCRAP", "note", "Unsafe");
            closes.add(() -> call(app, "POST", RECALLS + "/" + id + "/close", admin, body));
        }
        Collections.shuffle(closes);
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            for (Future<HttpResponse<String>> answer : pool.invokeAll(closes)) {
                HttpResponse<String> response = answer.get(60, TimeUnit.SECONDS);
                assertThat(response.statusCode()).as(response.body()).isIn(200, 409);
            }
        } finally {
            pool.shutdownNow();
        }
        JsonNode closed = json(ok(get(app, RECALLS + "/" + id, admin)));
        assertThat(closed.get("status").asString()).isEqualTo("CLOSED");
        long scraps = jdbc.sql("select count(*) from inventory_stock_documents where type = 'ISSUE' and made_by_module")
                .query(Long.class).single();
        if (closed.get("resolution").asString().equals("SCRAP")) {
            assertThat(scraps).isOne();
            assertStock(0, 0, 0, 0);
        } else {
            assertThat(scraps).isZero();
            assertStock(100, 0, 0, 100);
        }
        assertThat(jdbc.sql("select count(*) from inventory_stock_holds").query(Long.class).single()).isZero();
        assertEverythingAgrees();
    }

    /** Each inspection line's waiting and blocked goods are what Inventory holds for it, and the stock check finds nothing. */
    private static void assertEverythingAgrees() throws Exception {
        JsonNode report = json(ok(get(app, INVENTORY + "reconciliation", admin)));
        assertThat(report.get("totalDiscrepancies").asInt()).as(report.toString()).isZero();
        assertThat(report.get("holdDiscrepancies").asInt()).as(report.toString()).isZero();
        assertThat(jdbc.sql("""
                select count(*) from quality_inspection_lines l
                where l.quantity - l.released - l.scrapped - l.blocked <> coalesce((select h.quantity
                        from inventory_stock_holds h where h.holder = 'quality.inspection-line:' || l.id), 0)
                   or l.blocked <> coalesce((select h.quantity
                        from inventory_stock_holds h where h.holder = 'quality.blocked-line:' || l.id), 0)""").query(Long.class).single())
                .isZero();
    }

    private void assertStock(int onHand, int inspection, int blocked, int available) throws Exception {
        JsonNode level = json(ok(get(app, INVENTORY + "balances?warehouseId=" + warehouse + "&productId=" + hammer,
                admin))).get("items");
        if (level.isEmpty()) {
            assertThat(onHand).as("on hand").isZero();
            return;
        }
        JsonNode found = level.get(0);
        assertThat(found.get("onHand").decimalValue()).as("on hand").isEqualByComparingTo(String.valueOf(onHand));
        assertThat(found.get("inspection").decimalValue()).as("inspection")
                .isEqualByComparingTo(String.valueOf(inspection));
        assertThat(found.get("blocked").decimalValue()).as("blocked").isEqualByComparingTo(String.valueOf(blocked));
        assertThat(found.get("available").decimalValue()).as("available")
                .isEqualByComparingTo(String.valueOf(available));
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

    /** A confirmed order with everything dispatched. */
    private String dispatched(String quantity) throws Exception {
        String order = id(created(ORDERS, Map.of("customerId", shop, "warehouseId", warehouse, "lines",
                List.of(Map.of("productId", hammer, "unitId", pcs, "quantity", new BigDecimal(quantity))))));
        ok(call(app, "POST", ORDERS + "/" + order + "/confirm", admin, null));
        String dispatch = id(created(ORDERS + "/" + order + "/dispatches",
                Map.of("lines", List.of(Map.of("orderLine", 1, "quantity", new BigDecimal(quantity))))));
        ok(call(app, "POST", "/api/v1/sales/dispatches/" + dispatch + "/post", admin, null));
        return order;
    }

    private static Map<String, Object> decisions(String note, Map<?, ?>... lines) {
        Map<String, Object> request = new HashMap<>();
        request.put("note", note);
        request.put("lines", List.of(lines));
        return request;
    }

    private static Map<String, Object> decision(String line, String action) {
        return Map.of("lineId", line, "from", "WAITING", "action", action, "quantity", BigDecimal.ONE);
    }

    private static HttpResponse<String> decide(String id, String key, Map<String, Object> body) throws Exception {
        return TestApi.send(TestApi.request(app, INSPECTIONS + "/" + id + "/decisions")
                .header("Authorization", "Bearer " + admin)
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", key)
                .POST(HttpRequest.BodyPublishers.ofString(JsonMapper.builder().build().writeValueAsString(body))));
    }

    private void receive(String quantity) throws Exception {
        Map<String, Object> body = Map.of("warehouseId", warehouse, "lines",
                List.of(Map.of("productId", hammer, "unitId", pcs, "quantity", quantity)));
        ok(TestApi.send(TestApi.request(app, INVENTORY + "receipts")
                .header("Authorization", "Bearer " + admin)
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .POST(HttpRequest.BodyPublishers.ofString(JsonMapper.builder().build().writeValueAsString(body)))),
                201);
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
