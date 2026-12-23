package com.medusa.application;

import static com.medusa.application.TestApi.call;
import static com.medusa.application.TestApi.get;
import static com.medusa.application.TestApi.json;
import static com.medusa.application.TestApi.token;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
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
import tools.jackson.databind.json.JsonMapper;

/**
 * Dispatch and return posting when something breaks half-way, and when many are posted at once (V2
 * Phase 8, Step 7). A dispatch or return and its stock change are kept together or not at all.
 */
@Testcontainers(disabledWithoutDocker = true)
class SalesFailureIT {

    /** The writes of a dispatch post: Inventory's issue of reserved stock, then the order and the dispatch. */
    private static final List<String> DISPATCH_POINTS = List.of(
            "insert on inventory_stock_commands", "update on inventory_stock_reservations",
            "update on inventory_stock_balances", "insert on inventory_stock_documents",
            "insert on inventory_stock_document_lines", "insert on inventory_stock_movements",
            "update on inventory_stock_commands", "update on sales_order_lines", "update on sales_orders",
            "update on sales_dispatches", "insert on audit_events", "commit on sales_dispatches");

    /** The writes of a return post: Inventory's receipt, then the order and the return. */
    private static final List<String> RETURN_POINTS = List.of(
            "insert on inventory_stock_commands", "insert on inventory_stock_documents",
            "insert on inventory_stock_document_lines", "insert on inventory_stock_movements",
            "update on inventory_stock_balances", "update on inventory_stock_commands",
            "update on sales_order_lines", "update on sales_orders", "update on sales_returns",
            "insert on audit_events", "commit on sales_returns");

    private static final List<String> TABLES = List.of("inventory_stock_commands", "inventory_stock_documents",
            "inventory_stock_document_lines", "inventory_stock_movements", "inventory_stock_balances",
            "inventory_stock_reservations", "sales_orders", "sales_order_lines", "sales_dispatches",
            "sales_dispatch_lines", "sales_returns", "sales_return_lines", "audit_events");

    private static final String ORDERS = "/api/v1/sales/orders";
    private static final String DISPATCHES = "/api/v1/sales/dispatches";
    private static final String RETURNS = "/api/v1/sales/returns";
    private static final String INVENTORY = "/api/v1/inventory/";

    @Container
    static final PostgreSQLContainer POSTGRES = TestInstance.postgres();

    private static ConfigurableApplicationContext app;
    private static JdbcClient jdbc;
    private static String admin;

    private String warehouse;
    private String pcs;
    private String saw;
    private String shop;

    @BeforeAll
    static void start() throws Exception {
        app = TestInstance.startDevelopment(POSTGRES, "acme");
        jdbc = app.getBean(JdbcClient.class);
        admin = token(app);
        for (String module : List.of("medusa-warehouse", "medusa-inventory", "medusa-sales")) {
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
                truncate sales_return_lines, sales_returns, sales_dispatch_lines, sales_dispatches, sales_order_lines,
                    sales_orders, sales_number_sequences, sales_customer_contacts, sales_customer_addresses,
                    sales_customers, inventory_stock_commands, inventory_stock_movements, inventory_stock_balances,
                    inventory_stock_reservations, inventory_stock_hold_changes, inventory_stock_holds, inventory_stock_document_lines, inventory_stock_documents,
                    inventory_product_units, inventory_products, inventory_categories, inventory_units,
                    warehouse_warehouses, audit_events""").update();
        warehouse = id(created("/api/v1/warehouse/warehouses", Map.of("code", "MAIN", "name", "Main")));
        pcs = id(created(INVENTORY + "units", Map.of("code", "PCS", "name", "Piece", "decimalPlaces", 0)));
        saw = id(created(INVENTORY + "products", Map.of("code", "SAW", "name", "Saw", "baseUnitId", pcs)));
        shop = id(created("/api/v1/sales/customers", Map.of("code", "SHOP", "name", "Shop", "addresses",
                List.of(Map.of("label", "Store", "line1", "1 Main Road", "city", "Mumbai", "country", "IN")))));
        receive("100");
    }

    @AfterEach
    void nothingBrokenIsLeftBehind() {
        DISPATCH_POINTS.forEach(SalesFailureIT::heal);
        RETURN_POINTS.forEach(SalesFailureIT::heal);
    }

    @Test
    void aFailureAtAnyWriteOfADispatchLeavesNothingAndTheSamePostWorksLater() throws Exception {
        String order = confirmed("50");
        int sent = 0;
        for (String point : DISPATCH_POINTS) {
            String dispatch = id(created(ORDERS + "/" + order + "/dispatches", lines("1")));
            String before = snapshot();
            breakAt(point);
            HttpResponse<String> failed = call(app, "POST", DISPATCHES + "/" + dispatch + "/post", admin, null);
            assertThat(failed.statusCode()).as(point + ": " + failed.body()).isEqualTo(500);
            assertThat(failed.body()).doesNotContain("injected").doesNotContain("sales_").doesNotContain("inventory_");
            assertThat(snapshot()).as(point).isEqualTo(before);
            assertThat(status(get(app, DISPATCHES + "/" + dispatch, admin))).as(point).isEqualTo("DRAFT");

            heal(point);
            JsonNode posted = json(ok(call(app, "POST", DISPATCHES + "/" + dispatch + "/post", admin, null)));
            assertThat(posted.get("status").asString()).as(point).isEqualTo("POSTED");
            JsonNode again = json(ok(call(app, "POST", DISPATCHES + "/" + dispatch + "/post", admin, null)));
            assertThat(again.get("stockDocumentId").asString()).isEqualTo(posted.get("stockDocumentId").asString());
            sent++;
            assertStock(100 - sent, 50 - sent);
        }
        assertSalesMatchStock(order, sent, 0);
    }

    @Test
    void aFailureAtAnyWriteOfAReturnLeavesNothingAndTheSamePostWorksLater() throws Exception {
        String order = dispatched("40");
        int back = 0;
        for (String point : RETURN_POINTS) {
            String giveBack = id(created(ORDERS + "/" + order + "/returns", returned("1")));
            String before = snapshot();
            breakAt(point);
            HttpResponse<String> failed = call(app, "POST", RETURNS + "/" + giveBack + "/post", admin, null);
            assertThat(failed.statusCode()).as(point + ": " + failed.body()).isEqualTo(500);
            assertThat(failed.body()).doesNotContain("injected").doesNotContain("sales_").doesNotContain("inventory_");
            assertThat(snapshot()).as(point).isEqualTo(before);
            assertThat(status(get(app, RETURNS + "/" + giveBack, admin))).as(point).isEqualTo("DRAFT");

            heal(point);
            JsonNode posted = json(ok(call(app, "POST", RETURNS + "/" + giveBack + "/post", admin, null)));
            assertThat(posted.get("status").asString()).as(point).isEqualTo("POSTED");
            JsonNode again = json(ok(call(app, "POST", RETURNS + "/" + giveBack + "/post", admin, null)));
            assertThat(again.get("stockDocumentId").asString()).isEqualTo(posted.get("stockDocumentId").asString());
            back++;
            assertStock(60 + back, 0);
        }
        assertSalesMatchStock(order, 40, back);
    }

    /** What the database sees when the application crashes or the network fails in the middle of a post. */
    @Test
    void aConnectionLostHalfWayThroughADispatchLeavesNothingAndTheSamePostWorksLater() throws Exception {
        String order = confirmed("10");
        String dispatch = id(created(ORDERS + "/" + order + "/dispatches", lines("4")));
        String before = snapshot();
        try (Connection other = POSTGRES.createConnection("");
                Statement statement = other.createStatement();
                ExecutorService pool = Executors.newSingleThreadExecutor()) {
            other.setAutoCommit(false);
            statement.execute("select 1 from inventory_stock_balances for update");
            Future<HttpResponse<String>> answer = pool.submit(
                    () -> call(app, "POST", DISPATCHES + "/" + dispatch + "/post", admin, null));
            // The dispatch and the order are locked and the key is claimed; the stock totals are waiting.
            int session = waitingSession();
            jdbc.sql("select pg_terminate_backend(:pid)").param("pid", session).query(Boolean.class).single();
            assertThat(answer.get(30, TimeUnit.SECONDS).statusCode()).isEqualTo(500);
            other.rollback();
        }
        assertThat(snapshot()).isEqualTo(before);
        assertThat(status(call(app, "POST", DISPATCHES + "/" + dispatch + "/post", admin, null))).isEqualTo("POSTED");
        assertStock(96, 6);
        assertSalesMatchStock(order, 4, 0);
    }

    /** Each draft fits what is reserved on its own; together they ask for more. */
    @Test
    void manyDispatchesPostedAtOnceNeverSendMoreThanIsReserved() throws Exception {
        String order = confirmed("10");
        List<String> drafts = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            drafts.add(id(created(ORDERS + "/" + order + "/dispatches", lines("2"))));
        }
        assertThat(postAll(DISPATCHES, drafts)).contains(200);
        assertThat(jdbc.sql("select count(*) from sales_dispatches where status = 'POSTED'").query(Long.class)
                .single()).isEqualTo(5);
        assertStock(90, 0);
        assertThat(status(get(app, ORDERS + "/" + order, admin))).isEqualTo("DISPATCHED");
        assertSalesMatchStock(order, 10, 0);
    }

    /** Each draft fits what was dispatched on its own; together they would take back more. */
    @Test
    void manyReturnsPostedAtOnceNeverTakeBackMoreThanWasDispatched() throws Exception {
        String order = dispatched("10");
        List<String> drafts = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            drafts.add(id(created(ORDERS + "/" + order + "/returns", returned("2"))));
        }
        assertThat(postAll(RETURNS, drafts)).contains(200);
        assertThat(jdbc.sql("select count(*) from sales_returns where status = 'POSTED'").query(Long.class)
                .single()).isEqualTo(5);
        assertStock(100, 0);
        assertSalesMatchStock(order, 10, 10);
    }

    /** Posts each draft twice, all at once and shuffled; answers the statuses. */
    private static List<Integer> postAll(String path, List<String> drafts) throws Exception {
        List<Callable<HttpResponse<String>>> posts = new ArrayList<>();
        for (String draft : drafts) {
            for (int twice = 0; twice < 2; twice++) {
                posts.add(() -> call(app, "POST", path + "/" + draft + "/post", admin, null));
            }
        }
        Collections.shuffle(posts);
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
        return statuses;
    }

    /**
     * Posted dispatches and returns each have their own stock document and no other has one; the
     * order line, the documents and the stock check agree.
     */
    private static void assertSalesMatchStock(String order, int dispatched, int returned) throws Exception {
        assertThat(jdbc.sql("""
                select count(*) from sales_dispatches s
                where (s.status = 'POSTED') <> exists (
                    select 1 from inventory_stock_documents d where d.id = s.stock_document_id and d.type = 'ISSUE')""")
                .query(Long.class).single()).isZero();
        assertThat(jdbc.sql("""
                select count(*) from sales_returns s
                where (s.status = 'POSTED') <> exists (
                    select 1 from inventory_stock_documents d where d.id = s.stock_document_id and d.type = 'RECEIPT')""")
                .query(Long.class).single()).isZero();
        assertThat(jdbc.sql("select count(*) from inventory_stock_documents where made_by_module")
                .query(Long.class).single()).isEqualTo(jdbc.sql("""
                        select (select count(*) from sales_dispatches where status = 'POSTED')
                             + (select count(*) from sales_returns where status = 'POSTED')""")
                        .query(Long.class).single());
        JsonNode line = json(ok(get(app, ORDERS + "/" + order, admin))).get("lines").get(0);
        assertThat(line.get("dispatched").decimalValue()).isEqualByComparingTo(String.valueOf(dispatched));
        assertThat(line.get("returned").decimalValue()).isEqualByComparingTo(String.valueOf(returned));
        JsonNode report = json(ok(get(app, INVENTORY + "reconciliation", admin)));
        assertThat(report.get("totalDiscrepancies").asInt()).as(report.toString()).isZero();
        assertThat(report.get("reservationDiscrepancies").asInt()).as(report.toString()).isZero();
    }

    private void assertStock(int onHand, int reserved) throws Exception {
        JsonNode found = json(ok(get(app, "/api/v1/sales/availability?warehouseId=" + warehouse + "&productId=" + saw,
                admin))).get(0);
        assertThat(found.get("onHand").decimalValue()).as("on hand").isEqualByComparingTo(String.valueOf(onHand));
        assertThat(found.get("reserved").decimalValue()).as("reserved").isEqualByComparingTo(String.valueOf(reserved));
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

    private String confirmed(String quantity) throws Exception {
        String id = id(created(ORDERS, Map.of("customerId", shop, "warehouseId", warehouse, "lines",
                List.of(Map.of("productId", saw, "unitId", pcs, "quantity", new BigDecimal(quantity))))));
        ok(call(app, "POST", ORDERS + "/" + id + "/confirm", admin, null));
        return id;
    }

    /** A confirmed order with everything dispatched. */
    private String dispatched(String quantity) throws Exception {
        String order = confirmed(quantity);
        String dispatch = id(created(ORDERS + "/" + order + "/dispatches", lines(quantity)));
        ok(call(app, "POST", DISPATCHES + "/" + dispatch + "/post", admin, null));
        return order;
    }

    private static Map<String, Object> lines(String quantity) {
        return Map.of("lines", List.of(Map.of("orderLine", 1, "quantity", new BigDecimal(quantity))));
    }

    private static Map<String, Object> returned(String quantity) {
        return Map.of("reason", "Damaged", "lines",
                List.of(Map.of("orderLine", 1, "quantity", new BigDecimal(quantity))));
    }

    private void receive(String quantity) throws Exception {
        Map<String, Object> body = Map.of("warehouseId", warehouse, "lines",
                List.of(Map.of("productId", saw, "unitId", pcs, "quantity", quantity)));
        ok(TestApi.send(TestApi.request(app, INVENTORY + "receipts")
                .header("Authorization", "Bearer " + admin)
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .POST(HttpRequest.BodyPublishers.ofString(JsonMapper.builder().build().writeValueAsString(body)))),
                201);
    }

    private static String status(HttpResponse<String> response) {
        return json(ok(response)).get("status").asString();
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
