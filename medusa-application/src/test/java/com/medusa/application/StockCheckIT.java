package com.medusa.application;

import static com.medusa.application.TestApi.PASSWORD;
import static com.medusa.application.TestApi.assertProblem;
import static com.medusa.application.TestApi.call;
import static com.medusa.application.TestApi.get;
import static com.medusa.application.TestApi.json;
import static com.medusa.application.TestApi.token;
import static com.medusa.application.TestInstance.createRole;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.Arrays;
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

/** Comparing stock totals with the ledger, and repairing them (decision 30). */
@Testcontainers(disabledWithoutDocker = true)
class StockCheckIT {

    private static final String API = "/api/v1/inventory/";
    private static final String CHECK = API + "reconciliation";
    private static final String REPAIR = CHECK + "/repairs";

    @Container
    static final PostgreSQLContainer POSTGRES = TestInstance.postgres();

    private static ConfigurableApplicationContext app;
    private static JdbcClient jdbc;
    private static String admin;

    private String warehouse;
    private String pcs;
    private String hammer;
    private String saw;
    private String nails;

    @BeforeAll
    static void start() throws Exception {
        app = TestInstance.startDevelopment(POSTGRES, "acme");
        jdbc = app.getBean(JdbcClient.class);
        admin = token(app);
        for (String module : List.of("medusa-warehouse", "medusa-inventory")) {
            assertThat(call(app, "POST", "/api/v1/platform/modules/" + module + "/activate", admin, null)
                    .statusCode()).isEqualTo(200);
        }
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
        hammer = product("HAM");
        saw = product("SAW");
        nails = product("NAIL");
    }

    @Test
    void ordinaryWorkNeverLeavesADiscrepancy() throws Exception {
        assertThat(check().get("checkedStocks").asInt()).isZero();
        String receipt = move("receipts", hammer, "20").get("id").asString();
        move("receipts", saw, "5");
        move("issues", hammer, "3");
        assertThat(command("stock-documents/" + receipt + "/reverse", Map.of("note", "Used")).statusCode())
                .isEqualTo(422);
        String used = move("issues", saw, "2").get("id").asString();
        assertThat(command("stock-documents/" + used + "/reverse", Map.of("note", "Back")).statusCode()).isEqualTo(201);

        // Checks that run while stock moves see each posting completely or not at all.
        List<Callable<HttpResponse<String>>> requests = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            requests.add(() -> command("issues", document(hammer, "4")));
            requests.add(() -> get(app, CHECK, admin));
        }
        List<HttpResponse<String>> answers = together(requests);
        for (int i = 1; i < answers.size(); i += 2) {
            assertThat(answers.get(i).statusCode()).as(answers.get(i).body()).isEqualTo(200);
            assertThat(json(answers.get(i)).get("totalDiscrepancies").asInt()).as(answers.get(i).body()).isZero();
        }
        JsonNode report = check();
        assertThat(report.get("checkedStocks").asInt()).isEqualTo(2);
        assertThat(report.get("totalDiscrepancies").asInt()).isZero();
        assertThat(report.get("discrepancies").size()).isZero();
    }

    @Test
    void theCheckReportsEveryKindOfDiscrepancyAndChangesNothing() throws Exception {
        String receipt = move("receipts", hammer, "20").get("id").asString();
        move("receipts", saw, "5");
        inject("update inventory_stock_balances set on_hand = 17 where product_id = :p", hammer);
        inject("delete from inventory_stock_balances where product_id = :p", saw);
        jdbc.sql("""
                insert into inventory_stock_balances
                    (id, organization_id, product_id, warehouse_id, on_hand, updated_at)
                select gen_random_uuid(), organization_id, id, :w, 1, now() from inventory_products where id = :p""")
                .param("w", UUID.fromString(warehouse)).param("p", UUID.fromString(nails)).update();
        String before = snapshot();

        HttpResponse<String> response = TestApi.send(TestApi.request(app, CHECK)
                .header("Authorization", "Bearer " + admin).header("X-Correlation-ID", "check-1").GET());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        JsonNode report = json(response);
        assertThat(report.get("correlationId").asString()).isEqualTo("check-1");
        assertThat(report.get("checkedStocks").asInt()).isEqualTo(3);
        assertThat(report.get("totalDiscrepancies").asInt()).isEqualTo(3);
        // The largest difference first.
        assertThat(report.get("discrepancies").valueStream().map(StockCheckIT::describe))
                .containsExactly("SAW 5 0 -5", "HAM 20 17 -3", "NAIL 0 1 1");
        JsonNode missing = report.get("discrepancies").get(0);
        assertThat(missing.path("recordedAt").isString()).isFalse();
        assertThat(missing.path("lastMovementAt").isString()).isTrue();
        assertThat(missing.get("unit").get("code").asString()).isEqualTo("PCS");
        assertThat(missing.get("warehouse").get("code").asString()).isEqualTo("MAIN");
        assertThat(report.get("discrepancies").get(1).get("lastDocumentId").asString()).isEqualTo(receipt);
        assertThat(report.get("discrepancies").get(2).path("lastDocumentId").isString()).isFalse();

        check();
        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    void aRepairCorrectsOnlyTheTotalAndIsAudited() throws Exception {
        move("receipts", hammer, "20");
        move("receipts", saw, "5");
        inject("update inventory_stock_balances set on_hand = 17 where product_id = :p", hammer);
        inject("delete from inventory_stock_balances where product_id = :p", saw);
        String ledger = ledger();

        assertProblem(call(app, "POST", REPAIR, admin, repair(hammer, "20", "17", " ")), 400, "VALIDATION_FAILED");
        // Numbers that are out of date, on either side.
        assertProblem(call(app, "POST", REPAIR, admin, repair(hammer, "20", "16", "x")), 409, "CONFLICT");
        assertProblem(call(app, "POST", REPAIR, admin, repair(hammer, "19", "17", "x")), 409, "CONFLICT");
        assertThat(onHand(hammer)).isEqualByComparingTo("17");
        assertThat(repairs()).isEmpty();

        assertRepaired(repair(hammer, "20", "17", " Restored from backup "));
        assertRepaired(repair(saw, "5", "0", "Row was lost"));
        assertThat(onHand(hammer)).isEqualByComparingTo("20");
        assertThat(onHand(saw)).isEqualByComparingTo("5");
        assertThat(check().get("totalDiscrepancies").asInt()).isZero();
        assertThat(ledger()).isEqualTo(ledger);
        assertThat(repairs()).containsExactly(
                "product:" + hammer + " warehouse " + warehouse + ": 17 to 20. Restored from backup",
                "product:" + saw + " warehouse " + warehouse + ": 0 to 5. Row was lost");

        // Sending it again, or for stock that is right, changes nothing.
        assertProblem(call(app, "POST", REPAIR, admin, repair(hammer, "20", "17", "Again")), 409, "CONFLICT");
        assertProblem(call(app, "POST", REPAIR, admin, repair(nails, "0", "0", "None")), 409, "CONFLICT");
        assertThat(jdbc.sql("select count(*) from inventory_stock_balances where product_id = :p")
                .param("p", UUID.fromString(nails)).query(Integer.class).single()).isZero();
        assertThat(repairs()).hasSize(2);
    }

    @Test
    void aRepairWhileStockMovesLosesNoMovement() throws Exception {
        move("receipts", hammer, "100");
        inject("update inventory_stock_balances set on_hand = 90 where product_id = :p", hammer);
        List<Callable<HttpResponse<String>>> requests = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            requests.add(() -> command("issues", document(hammer, "2")));
            requests.add(() -> {
                HttpResponse<String> report = get(app, CHECK, admin);
                JsonNode found = json(report).get("discrepancies");
                return found.isEmpty() ? report : call(app, "POST", REPAIR, admin, repair(hammer,
                        found.get(0).get("expected").asString(), found.get(0).get("recorded").asString(), "Busy"));
            });
        }
        List<HttpResponse<String>> answers = together(requests);
        for (int i = 0; i < answers.size(); i += 2) {
            assertThat(answers.get(i).statusCode()).as(answers.get(i).body()).isEqualTo(201);
        }
        JsonNode left = check().get("discrepancies");
        if (!left.isEmpty()) {
            // Every attempt lost the race against an issue, which is allowed; now nothing moves.
            assertThat(describe(left.get(0))).isEqualTo("HAM 80 70 -10");
            assertRepaired(repair(hammer, "80", "70", "Quiet"));
        }
        assertThat(onHand(hammer)).isEqualByComparingTo("80");
        assertThat(repairs()).hasSize(1);
    }

    @Test
    void aLedgerBelowZeroCannotBeRepaired() throws Exception {
        move("receipts", hammer, "5");
        // Only possible by switching the protection off, as damage to the database might.
        jdbc.sql("""
                do $$ begin
                    set local session_replication_role = replica;
                    update inventory_stock_movements set quantity = -5;
                end $$""").update();
        assertThat(describe(check().get("discrepancies").get(0))).isEqualTo("HAM -5 5 10");
        assertProblem(call(app, "POST", REPAIR, admin, repair(hammer, "-5", "5", "Try")), 409, "CONFLICT");
        assertThat(onHand(hammer)).isEqualByComparingTo("5");
    }

    @Test
    void checkingAndRepairingAreSeparatePermissionsWithinOneOrganization() throws Exception {
        move("receipts", hammer, "20");
        inject("update inventory_stock_balances set on_hand = 17 where product_id = :p", hammer);
        String reader = user(null, "inventory.stock.read", "inventory.stock.adjust");
        String repairer = user(null, "inventory.stock.repair");
        Map<String, Object> repair = repair(hammer, "20", "17", "Fix");
        assertThat(json(get(app, CHECK, reader)).get("totalDiscrepancies").asInt()).isEqualTo(1);
        assertProblem(call(app, "POST", REPAIR, reader, repair), 403, "ACCESS_DENIED");
        assertProblem(get(app, CHECK, repairer), 403, "ACCESS_DENIED");

        UUID other = UUID.randomUUID();
        jdbc.sql("insert into organizations (id, code, name, active, created_at, updated_at)"
                + " values (:id, :code, 'Other', true, now(), now())")
                .param("id", other).param("code", "other-" + other.toString().substring(0, 8)).update();
        String stranger = user(other, "inventory.stock.read", "inventory.stock.repair");
        assertThat(json(get(app, CHECK, stranger)).get("checkedStocks").asInt()).isZero();
        assertProblem(call(app, "POST", REPAIR, stranger, repair), 404, "NOT_FOUND");
        assertThat(onHand(hammer)).isEqualByComparingTo("17");

        assertThat(call(app, "POST", REPAIR, repairer, repair).statusCode()).isEqualTo(204);
        assertThat(onHand(hammer)).isEqualByComparingTo("20");
    }

    private static JsonNode check() throws Exception {
        HttpResponse<String> response = get(app, CHECK, admin);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return json(response);
    }

    /** Code, expected, recorded and difference. */
    private static String describe(JsonNode discrepancy) {
        StringBuilder text = new StringBuilder(discrepancy.get("product").get("code").asString());
        for (String field : List.of("expected", "recorded", "difference")) {
            BigDecimal value = discrepancy.get(field).decimalValue();
            text.append(' ').append(value.signum() == 0 ? "0" : value.stripTrailingZeros().toPlainString());
        }
        return text.toString();
    }

    private Map<String, Object> repair(String product, String expected, String recorded, String reason) {
        return Map.of("productId", product, "warehouseId", warehouse, "expected", new BigDecimal(expected),
                "recorded", new BigDecimal(recorded), "reason", reason);
    }

    private static void assertRepaired(Map<String, Object> repair) throws Exception {
        HttpResponse<String> response = call(app, "POST", REPAIR, admin, repair);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(204);
    }

    private static void inject(String sql, String product) {
        assertThat(jdbc.sql(sql).param("p", UUID.fromString(product)).update()).isEqualTo(1);
    }

    private static List<String> repairs() {
        return jdbc.sql("""
                select target || ' ' || detail from audit_events
                where action = 'inventory.stock-total.repaired' order by created_at""").query(String.class).list();
    }

    private static String ledger() {
        return jdbc.sql("select string_agg(m::text, ';' order by id) from inventory_stock_movements m")
                .query(String.class).single();
    }

    private static String snapshot() {
        return ledger() + jdbc.sql("""
                select (select string_agg(b::text, ';' order by id) from inventory_stock_balances b)
                    || (select string_agg(d::text, ';' order by id) from inventory_stock_documents d)
                    || (select count(*) from audit_events)""").query(String.class).single();
    }

    private static BigDecimal onHand(String product) {
        return jdbc.sql("select coalesce(sum(on_hand), 0) from inventory_stock_balances where product_id = :p")
                .param("p", UUID.fromString(product)).query(BigDecimal.class).single();
    }

    private Map<String, Object> document(String product, String quantity) {
        return Map.of("warehouseId", warehouse, "lines", List.of(
                Map.of("productId", product, "unitId", pcs, "quantity", new BigDecimal(quantity))));
    }

    private JsonNode move(String command, String product, String quantity) throws Exception {
        HttpResponse<String> response = command(command, document(product, quantity));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        return json(response);
    }

    private static HttpResponse<String> command(String path, Object body) throws Exception {
        return TestApi.send(TestApi.request(app, API + path)
                .header("Authorization", "Bearer " + admin)
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .POST(HttpRequest.BodyPublishers.ofString(JsonMapper.builder().build().writeValueAsString(body))));
    }

    /** Sends all requests at once; the answers are in the same order. */
    private static List<HttpResponse<String>> together(List<Callable<HttpResponse<String>>> requests) throws Exception {
        List<HttpResponse<String>> answers = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(requests.size())) {
            for (Future<HttpResponse<String>> answer : pool.invokeAll(requests)) {
                answers.add(answer.get());
            }
        }
        return answers;
    }

    private String product(String code) throws Exception {
        return created(API + "products", Map.of("code", code, "name", code, "baseUnitId", pcs));
    }

    private static String created(String path, Map<String, Object> body) throws Exception {
        HttpResponse<String> response = call(app, "POST", path, admin, body);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        return json(response).get("id").asString();
    }

    /** @param organizationId null for the administrator's organization */
    private static String user(UUID organizationId, String... permissions) throws Exception {
        String name = "user-" + UUID.randomUUID().toString().substring(0, 8);
        String id = created("/api/v1/platform/users",
                Map.of("username", name, "email", name + "@example.com", "password", PASSWORD));
        List<Object> roles = new ArrayList<>();
        for (String key : Arrays.asList(permissions)) {
            roles.add(createRole(app, name + "-" + key, key));
        }
        assertThat(call(app, "PUT", "/api/v1/platform/users/" + id + "/roles", admin, Map.of("roleIds", roles))
                .statusCode()).isEqualTo(200);
        if (organizationId != null) {
            jdbc.sql("update user_organizations set organization_id = :organization where user_id = :user")
                    .param("organization", organizationId).param("user", UUID.fromString(id)).update();
        }
        return token(app, name);
    }
}
