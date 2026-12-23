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
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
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

/** Stock when something breaks half-way, and when everything happens at once (V2 Phase 5). */
@Testcontainers(disabledWithoutDocker = true)
class StockFailureIT {

    private static final String API = "/api/v1/inventory/";

    /** Every write of a stock command, in no particular order. */
    private static final List<String> WRITES = List.of(
            "insert on inventory_stock_commands", "insert on inventory_stock_documents",
            "insert on inventory_stock_document_lines", "update on inventory_stock_documents",
            "insert on inventory_stock_movements", "insert on inventory_stock_balances",
            "update on inventory_stock_balances", "insert on audit_events", "update on inventory_stock_commands");

    @Container
    static final PostgreSQLContainer POSTGRES = TestInstance.postgres();

    private static ConfigurableApplicationContext app;
    private static JdbcClient jdbc;
    private static String admin;

    private String warehouse;
    private String pcs;
    private String hammer;
    private String saw;

    @BeforeAll
    static void start() throws Exception {
        app = TestInstance.startDevelopment(POSTGRES, "acme");
        jdbc = app.getBean(JdbcClient.class);
        admin = token(app);
        for (String module : List.of("medusa-warehouse", "medusa-inventory")) {
            assertThat(call(app, "POST", "/api/v1/platform/modules/" + module + "/activate", admin, null)
                    .statusCode()).isEqualTo(200);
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
    void catalog() throws Exception {
        jdbc.sql("""
                truncate inventory_stock_commands, inventory_stock_movements, inventory_stock_balances, inventory_stock_reservations, inventory_stock_hold_changes, inventory_stock_holds,
                    inventory_stock_document_lines, inventory_stock_documents, inventory_product_units,
                    inventory_products, inventory_categories, inventory_units, warehouse_warehouses,
                    audit_events""").update();
        warehouse = created("/api/v1/warehouse/warehouses", Map.of("code", "MAIN", "name", "Main"));
        pcs = created(API + "units", Map.of("code", "PCS", "name", "Piece", "decimalPlaces", 0));
        hammer = created(API + "products", Map.of("code", "HAM", "name", "Hammer", "baseUnitId", pcs));
        saw = created(API + "products", Map.of("code", "SAW", "name", "Saw", "baseUnitId", pcs));
    }

    @AfterEach
    void nothingBrokenIsLeftBehind() {
        WRITES.forEach(StockFailureIT::heal);
        heal("commit on inventory_stock_movements");
    }

    @Test
    void aFailureAtAnyWriteLeavesNothingAndTheSameRequestWorksLater() throws Exception {
        String receipt = json(ok(send("receipts", key(), move("20", "20")))).get("id").asString();
        List<String> points = new ArrayList<>(WRITES);
        points.add("commit on inventory_stock_movements");
        int hammers = 20;
        for (String point : points) {
            for (String path : List.of("receipts", "issues", "stock-documents/" + receipt + "/reverse")) {
                Object body = switch (path) {
                    case "receipts" -> move("3", "3");
                    case "issues" -> move("1", "1");
                    default -> Map.of("note", "Part", "lines", List.of(Map.of("lineNumber", 1, "quantity", 1)));
                };
                String key = key();
                String before = snapshot();
                breakAt(point);
                HttpResponse<String> failed = send(path, key, body);
                assertThat(failed.statusCode()).as(point + ", " + path + ": " + failed.body()).isEqualTo(500);
                assertThat(failed.body()).doesNotContain("injected").doesNotContain("inventory_stock");
                assertThat(snapshot()).as(point + ", " + path).isEqualTo(before);

                heal(point);
                String id = json(ok(send(path, key, body))).get("id").asString();
                assertThat(json(ok(send(path, key, body))).get("id").asString()).isEqualTo(id);
                hammers += path.equals("receipts") ? 3 : -1;
                assertThat(onHand(hammer)).as(point + ", " + path).isEqualByComparingTo(String.valueOf(hammers));
            }
        }
        assertStockIsSound();
    }

    @Test
    void aFailedRepairChangesNothing() throws Exception {
        ok(send("receipts", key(), move("20", "5")));
        jdbc.sql("update inventory_stock_balances set on_hand = 17 where product_id = :p")
                .param("p", UUID.fromString(hammer)).update();
        Map<String, Object> repair = Map.of("productId", hammer, "warehouseId", warehouse, "expected", 20,
                "recorded", 17, "reason", "Wrong");
        for (String point : List.of("insert on inventory_stock_balances", "update on inventory_stock_balances",
                "insert on audit_events")) {
            String before = snapshot();
            breakAt(point);
            assertThat(call(app, "POST", API + "reconciliation/repairs", admin, repair).statusCode())
                    .as(point).isEqualTo(500);
            assertThat(snapshot()).as(point).isEqualTo(before);
            heal(point);
        }
        assertThat(call(app, "POST", API + "reconciliation/repairs", admin, repair).statusCode()).isEqualTo(204);
        assertStockIsSound();
    }

    /** What the database sees when the application crashes or the network fails in the middle of a posting. */
    @Test
    void aConnectionLostHalfWayLeavesNothingAndTheSameRequestWorksLater() throws Exception {
        ok(send("receipts", key(), move("20", "20")));
        String before = snapshot();
        String key = key();
        try (Connection other = POSTGRES.createConnection("");
                Statement statement = other.createStatement();
                ExecutorService pool = Executors.newSingleThreadExecutor()) {
            other.setAutoCommit(false);
            statement.execute("select 1 from inventory_stock_balances for update");
            Future<HttpResponse<String>> answer = pool.submit(() -> send("issues", key, move("5", "5")));
            // The document, its lines and the movements are written; the totals are waiting.
            int session = waitingSession();
            jdbc.sql("select pg_terminate_backend(:pid)").param("pid", session).query(Boolean.class).single();
            assertThat(answer.get(30, TimeUnit.SECONDS).statusCode()).isEqualTo(500);
            other.rollback();
        }
        assertThat(snapshot()).isEqualTo(before);
        ok(send("issues", key, move("5", "5")));
        ok(send("issues", key, move("5", "5")));
        assertThat(onHand(hammer)).isEqualByComparingTo("15");
        assertStockIsSound();
    }

    /** Every request goes out twice with one key, as a nervous user or a retrying client does. */
    @Test
    void everythingAtOnceKeepsStockSound() throws Exception {
        String receipt = json(ok(send("receipts", key(), move("60", "60")))).get("id").asString();
        List<String[]> requests = new ArrayList<>();
        for (int i = 0; i < 15; i++) {
            requests.add(new String[] {"receipts", key()});
            requests.add(new String[] {"issues", key()});
            requests.add(new String[] {"issues", key()});
            requests.add(new String[] {"adjustments", key()});
            requests.add(new String[] {"stock-documents/" + receipt + "/reverse", key()});
            requests.add(new String[] {"reconciliation", key()});
        }
        List<Callable<HttpResponse<String>>> calls = new ArrayList<>();
        for (String[] request : requests) {
            for (int twice = 0; twice < 2; twice++) {
                calls.add(() -> switch (request[0]) {
                    case "reconciliation" -> get(app, API + "reconciliation", admin);
                    case "receipts" -> send(request[0], request[1], move("4", "2"));
                    case "issues" -> send(request[0], request[1], move("7", "9"));
                    case "adjustments" -> send(request[0], request[1], Map.of("warehouseId", warehouse, "note", "Count",
                            "lines", List.of(line(saw, "3", "OUT"), line(hammer, "1", "IN"))));
                    default -> send(request[0], request[1], Map.of("note", "Part", "lines", List.of(
                            Map.of("lineNumber", 2, "quantity", 7), Map.of("lineNumber", 1, "quantity", 8))));
                });
            }
        }
        Collections.shuffle(calls, new Random(5));
        Set<String> documents = new HashSet<>(Set.of(receipt));
        int refused = 0;
        try (ExecutorService pool = Executors.newFixedThreadPool(16)) {
            for (Future<HttpResponse<String>> future : pool.invokeAll(calls)) {
                HttpResponse<String> answer = future.get();
                // No deadlock and no other error; a refusal is 422 (not enough) or 409 (nothing left).
                assertThat(answer.statusCode()).as(answer.body()).isIn(200, 201, 409, 422);
                if (answer.statusCode() == 201) {
                    documents.add(json(answer).get("id").asString());
                } else if (answer.statusCode() == 200) {
                    assertThat(json(answer).get("totalDiscrepancies").asInt()).isZero();
                } else {
                    refused++;
                }
            }
        }
        assertThat(refused).as("the stock is too small for everything").isPositive();
        assertThat(jdbc.sql("select count(*) from inventory_stock_documents").query(Integer.class).single())
                .isEqualTo(documents.size());
        assertThat(jdbc.sql("select count(*) from inventory_stock_commands where document_id is not null")
                .query(Integer.class).single()).isEqualTo(documents.size());
        assertStockIsSound();
    }

    private static void breakAt(String point) {
        String table = point.substring(point.indexOf(" on ") + 4);
        jdbc.sql(point.startsWith("commit")
                ? "create constraint trigger test_fail after insert on " + table
                        + " deferrable initially deferred for each row execute function test_fail()"
                : "create trigger test_fail before " + point + " for each row execute function test_fail()").update();
    }

    private static void heal(String point) {
        jdbc.sql("drop trigger if exists test_fail on " + point.substring(point.indexOf(" on ") + 4)).update();
    }

    /** The database session of the posting that waits for a lock. */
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
        throw new AssertionError("The posting never waited for the totals");
    }

    /** The totals equal the ledger, nothing is below zero, and no line is reversed by more than it moved. */
    private static void assertStockIsSound() throws Exception {
        JsonNode report = json(get(app, API + "reconciliation", admin));
        assertThat(report.get("totalDiscrepancies").asInt()).as(report.toString()).isZero();
        assertThat(jdbc.sql("select count(*) from inventory_stock_balances where on_hand < 0")
                .query(Integer.class).single()).isZero();
        assertThat(jdbc.sql("""
                select count(*) from inventory_stock_document_lines l where base_quantity < (
                    select sum(r.base_quantity) from inventory_stock_document_lines r where r.reverses_line_id = l.id)""")
                .query(Integer.class).single()).isZero();
        assertThat(jdbc.sql("""
                select count(*) from inventory_stock_document_lines l join inventory_stock_documents d on d.id = l.document_id
                where d.status = 'POSTED'
                  and not exists (select 1 from inventory_stock_movements m where m.line_id = l.id)""")
                .query(Integer.class).single()).isZero();
    }

    private static String snapshot() {
        StringBuilder all = new StringBuilder();
        for (String table : List.of("inventory_stock_commands", "inventory_stock_documents",
                "inventory_stock_document_lines", "inventory_stock_movements", "inventory_stock_balances",
                "audit_events")) {
            all.append(jdbc.sql("select coalesce(string_agg(t::text, ';' order by t::text), '') from " + table + " t")
                    .query(String.class).single()).append('\n');
        }
        return all.toString();
    }

    private static BigDecimal onHand(String product) {
        return jdbc.sql("select on_hand from inventory_stock_balances where product_id = :p")
                .param("p", UUID.fromString(product)).query(BigDecimal.class).single();
    }

    private static String key() {
        return UUID.randomUUID().toString();
    }

    private Map<String, Object> move(String hammers, String saws) {
        return Map.of("warehouseId", warehouse, "lines", List.of(line(hammer, hammers, null), line(saw, saws, null)));
    }

    private Map<String, Object> line(String product, String quantity, String direction) {
        Map<String, Object> line = Map.of("productId", product, "unitId", pcs, "quantity", new BigDecimal(quantity));
        if (direction == null) {
            return line;
        }
        Map<String, Object> withDirection = new HashMap<>(line);
        withDirection.put("direction", direction);
        return withDirection;
    }

    private static HttpResponse<String> send(String path, String key, Object body) throws Exception {
        return TestApi.send(TestApi.request(app, API + path)
                .header("Authorization", "Bearer " + admin)
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", key)
                .POST(HttpRequest.BodyPublishers.ofString(JsonMapper.builder().build().writeValueAsString(body))));
    }

    private static HttpResponse<String> ok(HttpResponse<String> response) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        return response;
    }

    private static String created(String path, Map<String, Object> body) throws Exception {
        return json(ok(call(app, "POST", path, admin, body))).get("id").asString();
    }
}
