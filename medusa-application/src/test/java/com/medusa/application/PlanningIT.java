package com.medusa.application;

import static com.medusa.application.TestApi.assertProblem;
import static com.medusa.application.TestApi.call;
import static com.medusa.application.TestApi.get;
import static com.medusa.application.TestApi.json;
import static com.medusa.application.TestApi.PASSWORD;
import static com.medusa.application.TestApi.token;
import static com.medusa.application.TestInstance.createRole;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.ArrayList;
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

/** Stock levels to keep and reorder suggestions that become requisitions (V2 Phase 9, Step 5). */
@Testcontainers(disabledWithoutDocker = true)
class PlanningIT {

    private static final String PLANS = "/api/v1/planning/stock-plans/";
    private static final String SUGGESTIONS = "/api/v1/planning/suggestions";

    @Container
    static final PostgreSQLContainer POSTGRES = TestInstance.postgres();

    private static ConfigurableApplicationContext app;
    private static JdbcClient jdbc;
    private static String admin;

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
        assertProblem(call(app, "POST", "/api/v1/platform/modules/medusa-planning/activate", admin, null), 409,
                "MODULE_DEPENDENCIES_INACTIVE");
        for (String module : List.of("medusa-warehouse", "medusa-inventory", "medusa-supplier", "medusa-procurement",
                "medusa-planning")) {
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
    void clean() throws Exception {
        jdbc.sql("update procurement_requisitions set purchase_order_id = null").update();
        jdbc.sql("""
                truncate planning_stock_plans, procurement_goods_receipt_lines, procurement_goods_receipts,
                    procurement_purchase_order_lines, procurement_purchase_orders, procurement_requisition_lines,
                    procurement_requisitions, procurement_number_sequences, supplier_products, supplier_suppliers,
                    supplier_categories, inventory_stock_commands, inventory_stock_movements,
                    inventory_stock_balances, inventory_stock_reservations, inventory_stock_hold_changes,
                    inventory_stock_holds, inventory_stock_document_lines, inventory_stock_documents,
                    inventory_product_units, inventory_products, inventory_categories, inventory_units,
                    warehouse_warehouses""").update();
        pcs = id(created("/api/v1/inventory/units", Map.of("code", "PCS", "name", "Piece", "decimalPlaces", 0)));
        box = id(created("/api/v1/inventory/units", Map.of("code", "BOX", "name", "Box", "decimalPlaces", 0)));
        hammer = id(created("/api/v1/inventory/products", Map.of("code", "HAM", "name", "Hammer", "baseUnitId", pcs,
                "units", List.of(Map.of("unitId", box, "factor", 12)))));
        saw = id(created("/api/v1/inventory/products", Map.of("code", "SAW", "name", "Saw", "baseUnitId", pcs)));
        main = id(created("/api/v1/warehouse/warehouses", Map.of("code", "MAIN", "name", "Main warehouse")));
        acme = id(created("/api/v1/supplier/suppliers", Map.of("code", "ACME", "name", "Acme Tools")));
        receive(hammer, "8");
    }

    @Test
    void suggestionsCountStockAndOrdersAndBecomeOneRequisition() throws Exception {
        JsonNode plan = json(ok(call(app, "PUT", PLANS + main + "/" + hammer, admin, plan("5", "10", "30", 7))));
        assertThat(plan.get("unit").get("code").asString()).isEqualTo("PCS");
        assertThat(plan.get("warehouse").get("code").asString()).isEqualTo("MAIN");
        ok(call(app, "PUT", PLANS + main + "/" + saw, admin, plan("1", "2", "10", 3)));
        assertThat(json(ok(get(app, "/api/v1/planning/stock-plans?warehouseId=" + main, admin))).get("totalItems").asLong()).isEqualTo(2);

        JsonNode suggested = json(ok(get(app, SUGGESTIONS + "?warehouseId=" + main, admin)));
        LocalDate today = LocalDate.parse(suggested.get("today").asString());
        assertThat(suggested.get("plans").asInt()).isEqualTo(2);
        assertThat(suggested.get("items").valueStream().map(item -> item.get("product").get("code").asString()
                + " " + item.get("quantity").decimalValue().stripTrailingZeros().toPlainString()
                + (item.get("belowMinimum").asBoolean() ? " short" : "")))
                .containsExactly("SAW 10 short", "HAM 22");
        assertThat(suggested.get("items").get(1).get("neededBy").asString()).isEqualTo(today.plusDays(7).toString());

        // A submitted purchase order of one box is on its way: 8 + 12 is above the reorder point.
        String order = id(created("/api/v1/procurement/purchase-orders", Map.of("supplierId", acme, "warehouseId", main,
                "lines", List.of(Map.of("productId", hammer, "unitId", box, "quantity", "1", "unitPrice", "40")))));
        ok(call(app, "POST", "/api/v1/procurement/purchase-orders/" + order + "/submit", admin, null));
        JsonNode after = json(ok(get(app, SUGGESTIONS + "?warehouseId=" + main, admin)));
        assertThat(after.get("items")).singleElement()
                .satisfies(item -> assertThat(item.get("product").get("code").asString()).isEqualTo("SAW"));

        JsonNode reordered = json(created("/api/v1/planning/suggestions/requisition",
                Map.of("warehouseId", main, "note", "Weekly reorder")));
        assertThat(reordered.get("requisitionNumber").asString()).startsWith("PR-");
        JsonNode requisition = json(ok(get(app, "/api/v1/procurement/requisitions/"
                + reordered.get("requisitionId").asString(), admin)));
        assertThat(requisition.get("status").asString()).isEqualTo("DRAFT");
        assertThat(requisition.get("note").asString()).isEqualTo("Weekly reorder");
        assertThat(requisition.get("neededBy").asString()).isEqualTo(today.plusDays(3).toString());
        assertThat(requisition.get("lines")).singleElement().satisfies(line -> {
            assertThat(line.get("product").get("code").asString()).isEqualTo("SAW");
            assertThat(line.get("quantity").decimalValue()).isEqualByComparingTo("10");
        });

        // The requisition counts as requested, so nothing is suggested twice.
        assertThat(json(ok(get(app, SUGGESTIONS + "?warehouseId=" + main, admin))).get("items")).isEmpty();
        assertProblem(call(app, "POST", "/api/v1/planning/suggestions/requisition", admin,
                Map.of("warehouseId", main)), 422, "UNPROCESSABLE_CONTENT");
        assertThat(jdbc.sql("select count(*) from procurement_requisitions").query(Long.class).single()).isOne();
    }

    /** Reorder pressed many times at once: one requisition, the others find nothing left to order. */
    @Test
    void manyReordersAtOnceMakeOneRequisition() throws Exception {
        ok(call(app, "PUT", PLANS + main + "/" + saw, admin, plan("1", "2", "10", 3)));
        ok(call(app, "PUT", PLANS + main + "/" + hammer, admin, plan("5", "10", "30", 7)));
        List<java.util.concurrent.Callable<Integer>> presses = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            presses.add(() -> call(app, "POST", "/api/v1/planning/suggestions/requisition", admin,
                    Map.of("warehouseId", main)).statusCode());
        }
        List<Integer> answers = new ArrayList<>();
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(6);
        try {
            for (java.util.concurrent.Future<Integer> answer : pool.invokeAll(presses)) {
                answers.add(answer.get());
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(answers).containsOnlyOnce(201).filteredOn(status -> status != 201).containsOnly(422);
        assertThat(jdbc.sql("select count(*) from procurement_requisitions").query(Long.class).single()).isOne();
        assertThat(jdbc.sql("select count(*) from procurement_requisition_lines").query(Long.class).single())
                .isEqualTo(2);
    }

    @Test
    void badPlansAreRefusedAndPlansCanBeRemoved() throws Exception {
        assertProblem(call(app, "PUT", PLANS + main + "/" + hammer, admin, plan("11", "10", "30", 7)), 422,
                "UNPROCESSABLE_CONTENT");
        assertProblem(call(app, "PUT", PLANS + main + "/" + hammer, admin, plan("5", "30", "30", 7)), 422,
                "UNPROCESSABLE_CONTENT");
        assertProblem(call(app, "PUT", PLANS + main + "/" + hammer, admin, plan("5", "10", "30.5", 7)), 422,
                "UNPROCESSABLE_CONTENT");
        assertProblem(call(app, "PUT", PLANS + main + "/" + hammer, admin, plan("5", "10", "30", 400)), 400,
                "VALIDATION_FAILED");
        assertProblem(call(app, "PUT", PLANS + main + "/" + UUID.randomUUID(), admin, plan("5", "10", "30", 7)), 404,
                "NOT_FOUND");
        assertProblem(call(app, "PUT", PLANS + UUID.randomUUID() + "/" + hammer, admin, plan("5", "10", "30", 7)), 404,
                "NOT_FOUND");
        assertThat(jdbc.sql("select count(*) from planning_stock_plans").query(Long.class).single()).isZero();

        ok(call(app, "PUT", PLANS + main + "/" + hammer, admin, plan("5", "10", "30", 7)));
        JsonNode changed = json(ok(call(app, "PUT", PLANS + main + "/" + hammer, admin, plan("0", "4", "20", 2))));
        assertThat(changed.get("maximum").decimalValue()).isEqualByComparingTo("20");
        assertThat(json(ok(get(app, SUGGESTIONS + "?warehouseId=" + main, admin))).get("items")).isEmpty();
        assertThat(call(app, "DELETE", PLANS + main + "/" + hammer, admin, null).statusCode()).isEqualTo(204);
        assertProblem(get(app, PLANS + main + "/" + hammer, admin), 404, "NOT_FOUND");
    }

    @Test
    void permissionsAndOtherOrganizationsAreEnforced() throws Exception {
        ok(call(app, "PUT", PLANS + main + "/" + saw, admin, plan("1", "2", "10", 3)));
        String reader = user(null, "planning.read");
        assertThat(json(ok(get(app, SUGGESTIONS + "?warehouseId=" + main, reader))).get("items")).hasSize(1);
        assertThat(call(app, "PUT", PLANS + main + "/" + saw, reader, plan("1", "2", "10", 3)).statusCode())
                .isEqualTo(403);
        String planner = user(null, "planning.read", "planning.manage");
        assertThat(call(app, "POST", "/api/v1/planning/suggestions/requisition", planner,
                Map.of("warehouseId", main)).statusCode()).isEqualTo(403);
        assertThat(jdbc.sql("select count(*) from procurement_requisitions").query(Long.class).single()).isZero();
        String buyer = user(null, "planning.read", "planning.manage", "procurement.requisition.manage");
        ok(call(app, "POST", "/api/v1/planning/suggestions/requisition", buyer, Map.of("warehouseId", main)), 201);

        UUID other = UUID.randomUUID();
        jdbc.sql("insert into organizations values (:id, :code, 'Other', true, now(), now())")
                .param("id", other).param("code", "other-" + other.toString().substring(0, 8)).update();
        String stranger = user(other, "planning.read", "planning.manage");
        assertThat(json(ok(get(app, "/api/v1/planning/stock-plans", stranger))).get("totalItems").asLong()).isZero();
        assertProblem(get(app, PLANS + main + "/" + saw, stranger), 404, "NOT_FOUND");
        assertProblem(get(app, SUGGESTIONS + "?warehouseId=" + main, stranger), 404, "NOT_FOUND");
        assertProblem(call(app, "PUT", PLANS + main + "/" + saw, stranger, plan("1", "2", "10", 3)), 404,
                "NOT_FOUND");
    }

    private static Map<String, Object> plan(String minimum, String reorderPoint, String maximum, int leadTimeDays) {
        return Map.of("minimum", minimum, "reorderPoint", reorderPoint, "maximum", maximum,
                "leadTimeDays", leadTimeDays);
    }

    private void receive(String product, String quantity) throws Exception {
        Map<String, Object> body = Map.of("warehouseId", main, "lines",
                List.of(Map.of("productId", product, "unitId", pcs, "quantity", quantity)));
        ok(TestApi.send(TestApi.request(app, "/api/v1/inventory/receipts")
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
