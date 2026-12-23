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

/** Inspections of returned goods: held, then released, blocked or scrapped (V2 Phase 9, Step 2). */
@Testcontainers(disabledWithoutDocker = true)
class QualityIT {

    private static final String ORDERS = "/api/v1/sales/orders";
    private static final String INVENTORY = "/api/v1/inventory/";
    private static final String RETURNS = "/api/v1/sales/returns";
    private static final String INSPECTIONS = "/api/v1/quality/inspections";
    private static final String QUALITY_MODULE = "/api/v1/platform/modules/medusa-quality/";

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
        assertProblem(call(app, "POST", QUALITY_MODULE + "activate", admin, null), 409,
                "MODULE_DEPENDENCIES_INACTIVE");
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
                truncate quality_decision_requests, quality_inspection_decisions, quality_inspection_lines,
                    quality_inspections, quality_number_sequences,
                    sales_return_lines, sales_returns, sales_dispatch_lines, sales_dispatches, sales_order_lines,
                    sales_orders, sales_number_sequences, sales_customer_contacts, sales_customer_addresses,
                    sales_customers, inventory_stock_commands, inventory_stock_movements, inventory_stock_balances,
                    inventory_stock_reservations, inventory_stock_hold_changes, inventory_stock_holds,
                    inventory_stock_document_lines, inventory_stock_documents, inventory_product_units,
                    inventory_products, inventory_categories, inventory_units, warehouse_warehouses""").update();
        warehouse = id(created("/api/v1/warehouse/warehouses", Map.of("code", "MAIN", "name", "Main")));
        pcs = id(created(INVENTORY + "units", Map.of("code", "PCS", "name", "Piece", "decimalPlaces", 0)));
        hammer = id(created(INVENTORY + "products", Map.of("code", "HAM", "name", "Hammer", "baseUnitId", pcs)));
        shop = id(created("/api/v1/sales/customers", Map.of("code", "SHOP", "name", "Shop", "addresses",
                List.of(Map.of("label", "Store", "line1", "1 Main Road", "city", "Mumbai", "country", "IN")))));
        receive("30");
    }

    @Test
    void returnedGoodsWaitForInspectionAndAreThenReleasedBlockedOrScrapped() throws Exception {
        returned("10", "6");
        assertStock("26", "6", "0", "20");
        JsonNode list = json(ok(get(app, INSPECTIONS + "?status=OPEN", admin)));
        assertThat(list.get("totalItems").asLong()).isOne();
        JsonNode inspection = list.get("items").get(0);
        assertThat(inspection.get("number").asString()).isEqualTo("QI-00001");
        assertThat(inspection.get("sourceReference").asString()).isEqualTo("RT-00001");
        assertThat(inspection.get("waiting").decimalValue()).isEqualByComparingTo("6");
        String id = inspection.get("id").asString();
        JsonNode opened = json(ok(get(app, INSPECTIONS + "/" + id, admin)));
        String line = opened.get("lines").get(0).get("id").asString();
        assertThat(opened.get("lines").get(0).get("product").get("code").asString()).isEqualTo("HAM");
        assertThat(opened.get("sourceNote").asString()).startsWith("Returned against SO-");

        String key = UUID.randomUUID().toString();
        Map<String, Object> first = decisions("Cracked heads", decision(line, "WAITING", "RELEASE", "2"),
                decision(line, "WAITING", "BLOCK", "3"), decision(line, "WAITING", "SCRAP", "1"));
        JsonNode decided = json(ok(decide(id, key, first)));
        assertThat(decided.get("status").asString()).isEqualTo("BLOCKED");
        assertLine(decided, "0", "3", "2", "1");
        assertStock("25", "0", "3", "22");
        // Sent again: nothing more is decided. Other content under the same key is refused.
        assertLine(json(ok(decide(id, key, first))), "0", "3", "2", "1");
        assertProblem(decide(id, key, decisions("Cracked heads", decision(line, "BLOCKED", "SCRAP", "1"))), 409,
                "CONFLICT");

        JsonNode done = json(ok(decide(id, UUID.randomUUID().toString(), decisions("Two were fine after all",
                decision(line, "BLOCKED", "RELEASE", "2"), decision(line, "BLOCKED", "SCRAP", "1")))));
        assertThat(done.get("status").asString()).isEqualTo("DONE");
        assertThat(done.get("finishedAt").isNull()).isFalse();
        assertLine(done, "0", "0", "4", "2");
        assertStock("24", "0", "0", "24");
        assertThat(done.get("decisions")).hasSize(5);
        assertThat(jdbc.sql("""
                select count(*) from inventory_stock_documents
                where type = 'ISSUE' and reference = 'QI-00001' and made_by_module""").query(Long.class).single())
                .isEqualTo(2);
        assertThat(jdbc.sql("select count(*) from inventory_stock_holds").query(Long.class).single()).isZero();
        JsonNode check = json(ok(get(app, INVENTORY + "reconciliation", admin)));
        assertThat(check.get("totalDiscrepancies").asLong()).isZero();
        assertProblem(decide(id, UUID.randomUUID().toString(), decisions(null, decision(line, "WAITING", "RELEASE",
                "1"))), 409, "CONFLICT");
    }

    @Test
    void aDecisionThatDoesNotFitIsRefusedAndChangesNothing() throws Exception {
        returned("10", "4");
        JsonNode inspection = json(ok(get(app, INSPECTIONS, admin))).get("items").get(0);
        String id = inspection.get("id").asString();
        String line = json(ok(get(app, INSPECTIONS + "/" + id, admin))).get("lines").get(0).get("id").asString();

        assertProblem(decide(id, UUID.randomUUID().toString(), decisions(null, decision(line, "WAITING", "RELEASE",
                "5"))), 409, "CONFLICT");
        assertProblem(decide(id, UUID.randomUUID().toString(), decisions(null, decision(line, "WAITING", "SCRAP",
                "1"))), 422, "UNPROCESSABLE_CONTENT");
        assertProblem(decide(id, UUID.randomUUID().toString(), decisions("x", decision(line, "BLOCKED", "BLOCK",
                "1"))), 422, "UNPROCESSABLE_CONTENT");
        assertProblem(decide(id, UUID.randomUUID().toString(), decisions(null, decision(line, "WAITING", "RELEASE", "1"),
                decision(line, "WAITING", "RELEASE", "1"))), 422, "UNPROCESSABLE_CONTENT");
        // Together more than waits.
        assertProblem(decide(id, UUID.randomUUID().toString(), decisions("x", decision(line, "WAITING", "BLOCK", "3"),
                decision(line, "WAITING", "SCRAP", "2"))), 409, "CONFLICT");
        assertProblem(decide(id, UUID.randomUUID().toString(), decisions(null,
                decision(UUID.randomUUID().toString(), "WAITING", "RELEASE", "1"))), 422, "UNPROCESSABLE_CONTENT");
        assertProblem(decide(id, UUID.randomUUID().toString(), decisions(null, decision(line, "WAITING", "RELEASE",
                "1.5"))), 422, "UNPROCESSABLE_CONTENT");
        assertProblem(decide(id, UUID.randomUUID().toString(), decisions(null, decision(line, "WAITING", "RELEASE",
                "0"))), 400, "VALIDATION_FAILED");
        assertThat(decide(id, "short", decisions(null, decision(line, "WAITING", "RELEASE", "1"))).statusCode())
                .isEqualTo(400);
        assertProblem(decide(UUID.randomUUID().toString(), UUID.randomUUID().toString(), decisions(null,
                decision(line, "WAITING", "RELEASE", "1"))), 404, "NOT_FOUND");

        assertStock("24", "4", "0", "20");
        assertThat(jdbc.sql("select count(*) from quality_inspection_decisions").query(Long.class).single()).isZero();
        assertThat(jdbc.sql("select count(*) from quality_decision_requests").query(Long.class).single()).isZero();
        assertThatChangesAreRefused();
    }

    @Test
    void twoInspectorsAtOnceCannotDecideTheSameGoodsTwice() throws Exception {
        returned("10", "6");
        String id = json(ok(get(app, INSPECTIONS, admin))).get("items").get(0).get("id").asString();
        String line = json(ok(get(app, INSPECTIONS + "/" + id, admin))).get("lines").get(0).get("id").asString();
        List<Callable<Integer>> attempts = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            attempts.add(() -> decide(id, UUID.randomUUID().toString(), decisions(null,
                    decision(line, "WAITING", "RELEASE", "4"))).statusCode());
        }
        ExecutorService pool = Executors.newFixedThreadPool(6);
        List<Integer> answers = new ArrayList<>();
        try {
            for (Future<Integer> answer : pool.invokeAll(attempts)) {
                answers.add(answer.get());
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(answers).containsOnlyOnce(200).filteredOn(status -> status != 200).containsOnly(409);
        assertStock("26", "2", "0", "24");
    }

    @Test
    void withoutQualityReturnedGoodsAreAvailableAtOnce() throws Exception {
        ok(call(app, "POST", QUALITY_MODULE + "deactivate", admin, null));
        try {
            returned("10", "6");
            assertStock("26", "0", "0", "26");
            assertProblem(get(app, INSPECTIONS, admin), 403, "MODULE_INACTIVE");
        } finally {
            ok(call(app, "POST", QUALITY_MODULE + "activate", admin, null));
        }
        assertThat(json(ok(get(app, INSPECTIONS, admin))).get("totalItems").asLong()).isZero();
    }

    @Test
    void permissionsAndOtherOrganizationsAreEnforced() throws Exception {
        returned("10", "2");
        String id = json(ok(get(app, INSPECTIONS, admin))).get("items").get(0).get("id").asString();
        String line = json(ok(get(app, INSPECTIONS + "/" + id, admin))).get("lines").get(0).get("id").asString();
        Map<String, Object> release = decisions(null, decision(line, "WAITING", "RELEASE", "1"));

        UUID other = UUID.randomUUID();
        jdbc.sql("insert into organizations values (:id, :code, 'Other', true, now(), now())")
                .param("id", other).param("code", "other-" + other.toString().substring(0, 8)).update();
        String stranger = user(other, "quality.inspection.read", "quality.inspection.decide");
        assertProblem(get(app, INSPECTIONS + "/" + id, stranger), 404, "NOT_FOUND");
        assertProblem(decide(id, UUID.randomUUID().toString(), release, stranger), 404, "NOT_FOUND");
        assertThat(json(ok(get(app, INSPECTIONS, stranger))).get("totalItems").asLong()).isZero();

        String reader = user(null, "quality.inspection.read");
        assertThat(json(ok(get(app, INSPECTIONS + "/" + id, reader))).get("number").asString()).isEqualTo("QI-00001");
        assertThat(decide(id, UUID.randomUUID().toString(), release, reader).statusCode()).isEqualTo(403);
        String salesClerk = user(null, "sales.order.read", "sales.return.manage");
        assertThat(get(app, INSPECTIONS, salesClerk).statusCode()).isEqualTo(403);
        String inspector = user(null, "quality.inspection.read", "quality.inspection.decide");
        ok(decide(id, UUID.randomUUID().toString(), release, inspector));
        assertStock("22", "1", "0", "21");
    }

    /** Dispatches {@code sent} hammers on a new order and posts a return of {@code back} of them. */
    private void returned(String sent, String back) throws Exception {
        String order = id(created(ORDERS, Map.of("customerId", shop, "warehouseId", warehouse, "lines",
                List.of(Map.of("productId", hammer, "unitId", pcs, "quantity", new BigDecimal(sent))))));
        ok(call(app, "POST", ORDERS + "/" + order + "/confirm", admin, null));
        String dispatch = id(created(ORDERS + "/" + order + "/dispatches",
                Map.of("lines", List.of(Map.of("orderLine", 1, "quantity", new BigDecimal(sent))))));
        ok(call(app, "POST", "/api/v1/sales/dispatches/" + dispatch + "/post", admin, null));
        String customerReturn = id(created(ORDERS + "/" + order + "/returns", Map.of("reason", "Damaged",
                "lines", List.of(Map.of("orderLine", 1, "quantity", new BigDecimal(back))))));
        ok(call(app, "POST", RETURNS + "/" + customerReturn + "/post", admin, null));
    }

    private static Map<String, Object> decisions(String note, Map<?, ?>... lines) {
        Map<String, Object> request = new HashMap<>();
        request.put("note", note);
        request.put("lines", List.of(lines));
        return request;
    }

    private static Map<String, Object> decision(String line, String from, String action, String quantity) {
        return Map.of("lineId", line, "from", from, "action", action, "quantity", new BigDecimal(quantity));
    }

    private static HttpResponse<String> decide(String id, String key, Map<String, Object> body) throws Exception {
        return decide(id, key, body, admin);
    }

    private static HttpResponse<String> decide(String id, String key, Map<String, Object> body, String token)
            throws Exception {
        return TestApi.send(TestApi.request(app, INSPECTIONS + "/" + id + "/decisions")
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", key)
                .POST(HttpRequest.BodyPublishers.ofString(JsonMapper.builder().build().writeValueAsString(body))));
    }

    private static void assertLine(JsonNode inspection, String waiting, String blocked, String released,
            String scrapped) {
        JsonNode line = inspection.get("lines").get(0);
        assertThat(line.get("waiting").decimalValue()).as("waiting").isEqualByComparingTo(waiting);
        assertThat(line.get("blocked").decimalValue()).as("blocked").isEqualByComparingTo(blocked);
        assertThat(line.get("released").decimalValue()).as("released").isEqualByComparingTo(released);
        assertThat(line.get("scrapped").decimalValue()).as("scrapped").isEqualByComparingTo(scrapped);
    }

    private void assertStock(String onHand, String inspection, String blocked, String available) throws Exception {
        JsonNode level = json(ok(get(app, INVENTORY + "balances?warehouseId=" + warehouse + "&productId=" + hammer,
                admin))).get("items").get(0);
        assertThat(level.get("onHand").decimalValue()).as("on hand").isEqualByComparingTo(onHand);
        assertThat(level.get("inspection").decimalValue()).as("inspection").isEqualByComparingTo(inspection);
        assertThat(level.get("blocked").decimalValue()).as("blocked").isEqualByComparingTo(blocked);
        assertThat(level.get("available").decimalValue()).as("available").isEqualByComparingTo(available);
    }

    private static void assertThatChangesAreRefused() {
        jdbc.sql("""
                insert into quality_inspection_decisions (id, organization_id, inspection_id, line_id, from_stage,
                    action, quantity, decided_at, decided_by)
                select gen_random_uuid(), l.organization_id, l.inspection_id, l.id, 'WAITING', 'RELEASE', 1, now(),
                    i.created_by
                from quality_inspection_lines l join quality_inspections i on i.id = l.inspection_id""").update();
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> jdbc.sql("update quality_inspection_decisions set note = 'changed'").update())
                .hasMessageContaining("cannot be changed or deleted");
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> jdbc.sql("delete from quality_inspection_decisions").update())
                .hasMessageContaining("cannot be changed or deleted");
    }

    private void receive(String quantity) throws Exception {
        Map<String, Object> body = Map.of("warehouseId", warehouse, "lines",
                List.of(Map.of("productId", hammer, "unitId", pcs, "quantity", quantity)));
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
