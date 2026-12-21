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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntFunction;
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

/** The stock commands over HTTP: idempotency, permissions, drafts, reversals and concurrency (decision 29). */
@Testcontainers(disabledWithoutDocker = true)
class StockCommandsIT {

    private static final String API = "/api/v1/inventory/";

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

    @BeforeAll
    static void start() throws Exception {
        app = TestInstance.startDevelopment(POSTGRES, "acme");
        jdbc = app.getBean(JdbcClient.class);
        admin = token(app);
    }

    @AfterAll
    static void stop() {
        if (app != null) {
            app.close();
        }
    }

    @BeforeEach
    void catalog() throws Exception {
        for (String module : List.of("medusa-warehouse", "medusa-inventory")) {
            assertThat(call(app, "POST", "/api/v1/platform/modules/" + module + "/activate", admin, null)
                    .statusCode()).isEqualTo(200);
        }
        jdbc.sql("""
                truncate inventory_stock_commands, inventory_stock_movements, inventory_stock_balances,
                    inventory_stock_document_lines, inventory_stock_documents, inventory_product_units,
                    inventory_products, inventory_categories, inventory_units, warehouse_warehouses,
                    audit_events""").update();
        warehouse = created("/api/v1/warehouse/warehouses", Map.of("code", "MAIN", "name", "Main"));
        pcs = created(API + "units", Map.of("code", "PCS", "name", "Piece", "decimalPlaces", 0));
        box = created(API + "units", Map.of("code", "BOX", "name", "Box", "decimalPlaces", 0));
        hammer = created(API + "products", Map.of("code", "HAM", "name", "Hammer", "baseUnitId", pcs,
                "units", List.of(Map.of("unitId", box, "factor", 12))));
        saw = created(API + "products", Map.of("code", "SAW", "name", "Saw", "baseUnitId", pcs));
    }

    @Test
    void receiptsIssuesAndAdjustmentsMoveStock() throws Exception {
        JsonNode receipt = ok(command("receipts", key(), move(line(hammer, box, "2"), line(saw, pcs, "5"))), 201);
        assertThat(receipt.get("type").asString()).isEqualTo("RECEIPT");
        assertThat(receipt.get("status").asString()).isEqualTo("POSTED");
        assertThat(receipt.get("lines").get(0).get("baseQuantity").decimalValue()).isEqualByComparingTo("24");
        assertThat(onHand(hammer)).isEqualByComparingTo("24");

        assertThat(ok(command("issues", key(), move(line(hammer, pcs, "4"))), 201).get("type").asString())
                .isEqualTo("ISSUE");
        assertThat(onHand(hammer)).isEqualByComparingTo("20");

        ok(command("adjustments", key(), adjustment("Stock count", adjust(hammer, "3", "OUT"), adjust(saw, "1", "IN"))),
                201);
        assertThat(onHand(hammer)).isEqualByComparingTo("17");
        assertThat(onHand(saw)).isEqualByComparingTo("6");

        assertProblem(command("issues", key(), move(line(hammer, box, "2"))), 422, "UNPROCESSABLE_CONTENT");
        assertProblem(command("adjustments", key(), adjustment(" ", adjust(hammer, "1", "IN"))), 400,
                "VALIDATION_FAILED");
        assertProblem(command("receipts", key(), move()), 400, "VALIDATION_FAILED");
        assertProblem(command("receipts", key(), move(line(hammer, pcs, "-1"))), 400, "VALIDATION_FAILED");
        assertThat(onHand(hammer)).isEqualByComparingTo("17");
        assertLedgerEqualsBalances();
    }

    @Test
    void repeatingACommandWithTheSameKeyNeverMovesStockTwice() throws Exception {
        String key = key();
        JsonNode first = ok(command("receipts", key, move(line(hammer, pcs, "10"))), 201);
        JsonNode repeated = ok(command("receipts", key, move(line(hammer, pcs, "10.00"))), 201);
        assertThat(repeated).isEqualTo(first);
        assertThat(onHand(hammer)).isEqualByComparingTo("10");
        assertThat(count("inventory_stock_documents")).isEqualTo(1);

        // The same key for anything else is refused.
        assertProblem(command("receipts", key, move(line(hammer, pcs, "11"))), 409, "CONFLICT");
        assertProblem(command("issues", key, move(line(hammer, pcs, "10"))), 409, "CONFLICT");
        assertThat(onHand(hammer)).isEqualByComparingTo("10");

        // A refused command does not use up its key.
        String later = key();
        assertProblem(command("issues", later, move(line(hammer, pcs, "15"))), 422, "UNPROCESSABLE_CONTENT");
        ok(command("receipts", key(), move(line(hammer, pcs, "5"))), 201);
        ok(command("issues", later, move(line(hammer, pcs, "15"))), 201);
        assertThat(onHand(hammer)).isEqualByComparingTo("0");

        // Every command needs a usable key.
        assertProblem(call(app, "POST", API + "receipts", admin, move(line(hammer, pcs, "1"))), 400, "BAD_REQUEST");
        assertProblem(command("receipts", "short", move(line(hammer, pcs, "1"))), 400, "BAD_REQUEST");
        assertLedgerEqualsBalances();
    }

    @Test
    void theSameRequestSentManyTimesAtOnceMovesStockOnce() throws Exception {
        String key = key();
        List<HttpResponse<String>> answers = together(8, i -> () ->
                command("receipts", key, move(line(hammer, pcs, "10"))));
        assertThat(answers).allSatisfy(answer -> assertThat(answer.statusCode()).as(answer.body()).isEqualTo(201));
        assertThat(answers.stream().map(answer -> json(answer).get("id").asString()).distinct()).hasSize(1);
        assertThat(onHand(hammer)).isEqualByComparingTo("10");
        assertLedgerEqualsBalances();
    }

    @Test
    void issuesAtTheSameTimeCannotTakeMoreThanThereIs() throws Exception {
        ok(command("receipts", key(), move(line(hammer, pcs, "10"), line(saw, pcs, "10"))), 201);
        // The products are named in opposite orders, which would deadlock without a fixed lock order.
        List<HttpResponse<String>> answers = together(8, i -> () -> command("issues", key(), i % 2 == 0
                ? move(line(hammer, pcs, "3"), line(saw, pcs, "3"))
                : move(line(saw, pcs, "3"), line(hammer, pcs, "3"))));
        assertThat(answers.stream().map(HttpResponse::statusCode).filter(status -> status == 201)).hasSize(3);
        assertThat(answers.stream().map(HttpResponse::statusCode).filter(status -> status == 422)).hasSize(5);
        assertThat(onHand(hammer)).isEqualByComparingTo("1");
        assertThat(onHand(saw)).isEqualByComparingTo("1");
        assertLedgerEqualsBalances();
    }

    @Test
    void draftsMoveNothingUntilPostedAndCanBeCancelled() throws Exception {
        JsonNode draft = ok(command("receipts", key(), draft(line(hammer, pcs, "10"))), 201);
        String id = draft.get("id").asString();
        assertThat(draft.get("status").asString()).isEqualTo("DRAFT");
        assertThat(onHand(hammer)).isEqualByComparingTo("0");

        String key = key();
        JsonNode posted = ok(command("stock-documents/" + id + "/post", key, null), 200);
        assertThat(posted.get("status").asString()).isEqualTo("POSTED");
        assertThat(ok(command("stock-documents/" + id + "/post", key, null), 200)).isEqualTo(posted);
        assertProblem(command("stock-documents/" + id + "/post", key(), null), 409, "CONFLICT");
        assertProblem(command("stock-documents/" + id + "/cancel", key(), null), 409, "CONFLICT");
        assertThat(onHand(hammer)).isEqualByComparingTo("10");

        String other = ok(command("issues", key(), draft(line(hammer, pcs, "1"))), 201).get("id").asString();
        assertThat(ok(command("stock-documents/" + other + "/cancel", key(), null), 200).get("status").asString())
                .isEqualTo("CANCELLED");
        assertProblem(command("stock-documents/" + other + "/post", key(), null), 409, "CONFLICT");
        assertProblem(command("stock-documents/" + UUID.randomUUID() + "/post", key(), null), 404, "NOT_FOUND");

        // Different people posting one draft at once: one succeeds, the others are told it is posted.
        String contested = ok(command("receipts", key(), draft(line(saw, pcs, "7"))), 201).get("id").asString();
        List<HttpResponse<String>> answers = together(6, i -> () ->
                command("stock-documents/" + contested + "/post", key(), null));
        assertThat(answers.stream().map(HttpResponse::statusCode).sorted()).containsExactly(200, 409, 409, 409, 409, 409);
        assertThat(onHand(saw)).isEqualByComparingTo("7");
        assertLedgerEqualsBalances();
    }

    @Test
    void aReversalUndoesADocumentOnceAndKeepsTheOriginal() throws Exception {
        String receipt = ok(command("receipts", key(), move(line(hammer, box, "2"), line(saw, pcs, "5"))), 201)
                .get("id").asString();
        assertProblem(command("stock-documents/" + receipt + "/reverse", key(), Map.of("note", "")), 400,
                "VALIDATION_FAILED");

        String key = key();
        JsonNode reversal = ok(command("stock-documents/" + receipt + "/reverse", key, Map.of("note", "Wrong supplier")),
                201);
        assertThat(reversal.get("type").asString()).isEqualTo("REVERSAL");
        assertThat(reversal.get("status").asString()).isEqualTo("POSTED");
        assertThat(reversal.get("reversesId").asString()).isEqualTo(receipt);
        assertThat(reversal.get("lines").get(0).get("direction").asString()).isEqualTo("OUT");
        assertThat(reversal.get("lines").get(0).get("quantity").decimalValue()).isEqualByComparingTo("2");
        assertThat(onHand(hammer)).isEqualByComparingTo("0");
        assertThat(onHand(saw)).isEqualByComparingTo("0");

        JsonNode original = json(get(app, API + "stock-documents/" + receipt, admin));
        assertThat(original.get("status").asString()).isEqualTo("POSTED");
        assertThat(original.get("reversedById").asString()).isEqualTo(reversal.get("id").asString());
        JsonNode list = json(get(app, API + "stock-documents?type=RECEIPT", admin));
        assertThat(list.get("items").get(0).get("reversed").asBoolean()).isTrue();

        // Repeating is harmless; a second reversal, or reversing the reversal, is refused.
        assertThat(ok(command("stock-documents/" + receipt + "/reverse", key, Map.of("note", "Wrong supplier")), 201)
                .get("id")).isEqualTo(reversal.get("id"));
        assertProblem(command("stock-documents/" + receipt + "/reverse", key(), Map.of("note", "Again")), 409, "CONFLICT");
        assertProblem(command("stock-documents/" + reversal.get("id").asString() + "/reverse", key(),
                Map.of("note", "Undo")), 409, "CONFLICT");

        // Stock that is already used cannot be taken back.
        String used = ok(command("receipts", key(), move(line(hammer, pcs, "10"))), 201).get("id").asString();
        String issue = ok(command("issues", key(), move(line(hammer, pcs, "1"))), 201).get("id").asString();
        assertProblem(command("stock-documents/" + used + "/reverse", key(), Map.of("note", "Late")), 422,
                "UNPROCESSABLE_CONTENT");
        ok(command("stock-documents/" + issue + "/reverse", key(), Map.of("note", "Returned")), 201);
        assertThat(onHand(hammer)).isEqualByComparingTo("10");

        // Many reversals of one document at once: exactly one happens.
        List<HttpResponse<String>> answers = together(6, i -> () ->
                command("stock-documents/" + used + "/reverse", key(), Map.of("note", "Together")));
        assertThat(answers.stream().map(HttpResponse::statusCode).sorted()).containsExactly(201, 409, 409, 409, 409, 409);
        assertThat(onHand(hammer)).isEqualByComparingTo("0");

        String draft = ok(command("receipts", key(), draft(line(hammer, pcs, "1"))), 201).get("id").asString();
        assertProblem(command("stock-documents/" + draft + "/reverse", key(), Map.of("note", "Draft")), 409, "CONFLICT");
        assertLedgerEqualsBalances();
    }

    @Test
    void eachCommandNeedsItsOwnPermission() throws Exception {
        String receipt = ok(command("receipts", key(), move(line(hammer, pcs, "10"))), 201).get("id").asString();
        String issueDraft = ok(command("issues", key(), draft(line(hammer, pcs, "1"))), 201).get("id").asString();
        String receiver = user(null, "inventory.stock.receive");
        String reader = user(null, "inventory.stock.read");

        assertThat(command(receiver, "receipts", key(), move(line(hammer, pcs, "1"))).statusCode()).isEqualTo(201);
        for (String denied : List.of("issues", "stock-documents/" + issueDraft + "/post",
                "stock-documents/" + issueDraft + "/cancel")) {
            assertProblem(command(receiver, denied, key(), move(line(hammer, pcs, "1"))), 403, "ACCESS_DENIED");
        }
        assertProblem(command(receiver, "adjustments", key(), adjustment("Count", adjust(hammer, "1", "IN"))), 403,
                "ACCESS_DENIED");
        assertProblem(command(receiver, "stock-documents/" + receipt + "/reverse", key(), Map.of("note", "No")), 403,
                "ACCESS_DENIED");
        assertProblem(command(reader, "receipts", key(), move(line(hammer, pcs, "1"))), 403, "ACCESS_DENIED");
        assertProblem(command(reader, "stock-documents/" + UUID.randomUUID() + "/post", key(), null), 403,
                "ACCESS_DENIED");
        assertThat(onHand(hammer)).isEqualByComparingTo("11");
    }

    @Test
    void anotherOrganizationCannotTouchDocumentsButMayUseTheSameKey() throws Exception {
        String key = key();
        String draft = ok(command("receipts", key, draft(line(hammer, pcs, "10"))), 201).get("id").asString();
        UUID other = UUID.randomUUID();
        jdbc.sql("insert into organizations (id, code, name, active, created_at, updated_at)"
                + " values (:id, :code, 'Other', true, now(), now())")
                .param("id", other).param("code", "other-" + other.toString().substring(0, 8)).update();
        String stranger = user(other, "inventory.stock.receive", "inventory.stock.reverse");

        assertProblem(command(stranger, "stock-documents/" + draft + "/post", key(), null), 404, "NOT_FOUND");
        assertProblem(command(stranger, "stock-documents/" + draft + "/reverse", key(), Map.of("note", "x")), 404,
                "NOT_FOUND");
        // Its key is its own: this is judged as a new request, which fails on the foreign warehouse.
        assertProblem(command(stranger, "receipts", key, draft(line(hammer, pcs, "10"))), 422, "UNPROCESSABLE_CONTENT");
    }

    @Test
    void anInactiveModuleRefusesCommands() throws Exception {
        assertThat(call(app, "POST", "/api/v1/platform/modules/medusa-inventory/deactivate", admin, null).statusCode())
                .isEqualTo(200);
        HttpResponse<String> refused = command("receipts", key(), move(line(hammer, pcs, "1")));
        assertThat(refused.statusCode()).isBetween(400, 499);
        assertThat(count("inventory_stock_documents")).isZero();
    }

    private static String key() {
        return UUID.randomUUID().toString();
    }

    private static HttpResponse<String> command(String path, String key, Object body) throws Exception {
        return command(admin, path, key, body);
    }

    private static HttpResponse<String> command(String token, String path, String key, Object body) throws Exception {
        return TestApi.send(TestApi.request(app, API + path)
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", key)
                .POST(body == null
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(JsonMapper.builder().build().writeValueAsString(body))));
    }

    /** Starts all requests together and waits for every answer. */
    private static List<HttpResponse<String>> together(int count, IntFunction<Callable<HttpResponse<String>>> request)
            throws Exception {
        List<Callable<HttpResponse<String>>> requests = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            requests.add(request.apply(i));
        }
        List<HttpResponse<String>> answers = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(count)) {
            for (Future<HttpResponse<String>> answer : pool.invokeAll(requests)) {
                answers.add(answer.get());
            }
        }
        return answers;
    }

    private static JsonNode ok(HttpResponse<String> response, int status) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        return json(response);
    }

    private Map<String, Object> move(Object... lines) {
        return new HashMap<>(Map.of("warehouseId", warehouse, "lines", List.of(lines)));
    }

    private Map<String, Object> draft(Object... lines) {
        Map<String, Object> request = move(lines);
        request.put("draft", true);
        return request;
    }

    private Map<String, Object> adjustment(String note, Object... lines) {
        Map<String, Object> request = move(lines);
        request.put("note", note);
        return request;
    }

    private static Map<String, Object> line(String product, String unit, String quantity) {
        return Map.of("productId", product, "unitId", unit, "quantity", new BigDecimal(quantity));
    }

    private Map<String, Object> adjust(String product, String quantity, String direction) {
        return Map.of("productId", product, "unitId", pcs, "quantity", new BigDecimal(quantity), "direction", direction);
    }

    private static BigDecimal onHand(String product) {
        return jdbc.sql("select coalesce(sum(on_hand), 0) from inventory_stock_balances where product_id = :p")
                .param("p", UUID.fromString(product)).query(BigDecimal.class).single();
    }

    private static int count(String table) {
        return jdbc.sql("select count(*) from " + table).query(Integer.class).single();
    }

    private static void assertLedgerEqualsBalances() {
        assertThat(jdbc.sql("""
                select count(*)
                from (select product_id, warehouse_id, sum(quantity) as total
                      from inventory_stock_movements group by product_id, warehouse_id) m
                full join inventory_stock_balances b
                  on b.product_id = m.product_id and b.warehouse_id = m.warehouse_id
                where coalesce(m.total, 0) <> coalesce(b.on_hand, 0)""").query(Integer.class).single()).isZero();
    }

    private static String created(String path, Map<String, Object> body) throws Exception {
        return ok(call(app, "POST", path, admin, body), 201).get("id").asString();
    }

    /** @param organizationId null for the administrator's organization */
    private static String user(UUID organizationId, String... permissions) throws Exception {
        String name = "user-" + UUID.randomUUID().toString().substring(0, 8);
        String id = ok(call(app, "POST", "/api/v1/platform/users", admin,
                Map.of("username", name, "email", name + "@example.com", "password", PASSWORD)), 201)
                .get("id").asString();
        ok(call(app, "PUT", "/api/v1/platform/users/" + id + "/roles", admin, Map.of("roleIds",
                Arrays.stream(permissions).map(key -> createRole(app, name + "-" + key, key)).toList())), 200);
        if (organizationId != null) {
            jdbc.sql("update user_organizations set organization_id = :organization where user_id = :user")
                    .param("organization", organizationId).param("user", UUID.fromString(id)).update();
        }
        return token(app, name);
    }
}
