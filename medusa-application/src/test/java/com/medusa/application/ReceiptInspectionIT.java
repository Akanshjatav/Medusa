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

/** Purchased goods of chosen products wait for inspection on receipt (V2 Phase 9, Step 3). */
@Testcontainers(disabledWithoutDocker = true)
class ReceiptInspectionIT {

    private static final String ORDERS = "/api/v1/procurement/purchase-orders";
    private static final String RECEIPTS = "/api/v1/procurement/goods-receipts";
    private static final String RULES = "/api/v1/quality/product-rules/";
    private static final String INSPECTIONS = "/api/v1/quality/inspections";
    private static final String QUALITY_MODULE = "/api/v1/platform/modules/medusa-quality/";

    @Container
    static final PostgreSQLContainer POSTGRES = TestInstance.postgres();

    private static ConfigurableApplicationContext app;
    private static JdbcClient jdbc;
    private static String admin;
    private static String approver;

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
        for (String module : List.of("medusa-warehouse", "medusa-inventory", "medusa-supplier", "medusa-procurement",
                "medusa-quality")) {
            ok(call(app, "POST", "/api/v1/platform/modules/" + module + "/activate", admin, null));
        }
        approver = user(null, "procurement.order.read", "procurement.order.approve");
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
                truncate quality_product_rules, quality_decision_requests, quality_inspection_decisions,
                    quality_inspection_lines, quality_inspections, quality_number_sequences,
                    procurement_goods_receipt_lines, procurement_goods_receipts, procurement_purchase_order_lines,
                    procurement_purchase_orders, procurement_requisition_lines, procurement_requisitions,
                    procurement_number_sequences, supplier_products, supplier_suppliers, supplier_categories,
                    inventory_stock_commands, inventory_stock_movements, inventory_stock_balances,
                    inventory_stock_reservations, inventory_stock_hold_changes, inventory_stock_holds,
                    inventory_stock_document_lines, inventory_stock_documents, inventory_product_units,
                    inventory_products, inventory_categories, inventory_units, warehouse_warehouses""").update();
        pcs = id(created("/api/v1/inventory/units", Map.of("code", "PCS", "name", "Piece", "decimalPlaces", 0)));
        box = id(created("/api/v1/inventory/units", Map.of("code", "BOX", "name", "Box", "decimalPlaces", 0)));
        hammer = id(created("/api/v1/inventory/products", Map.of("code", "HAM", "name", "Hammer", "baseUnitId", pcs,
                "units", List.of(Map.of("unitId", box, "factor", 12)))));
        saw = id(created("/api/v1/inventory/products", Map.of("code", "SAW", "name", "Saw", "baseUnitId", pcs)));
        main = id(created("/api/v1/warehouse/warehouses", Map.of("code", "MAIN", "name", "Main warehouse")));
        acme = id(created("/api/v1/supplier/suppliers", Map.of("code", "ACME", "name", "Acme Tools")));
    }

    @Test
    void goodsOfChosenProductsWaitForInspectionAndOthersAreAvailable() throws Exception {
        assertThat(json(ok(get(app, RULES + hammer, admin))).get("inspectOnReceipt").asBoolean()).isFalse();
        JsonNode rule = json(ok(call(app, "PUT", RULES + hammer, admin,
                Map.of("inspectOnReceipt", true, "note", "Check the handles"))));
        assertThat(rule.get("product").get("code").asString()).isEqualTo("HAM");
        assertThat(rule.get("updatedAt").isNull()).isFalse();
        JsonNode rules = json(ok(get(app, RULES.substring(0, RULES.length() - 1), admin)));
        assertThat(rules.get("totalItems").asLong()).isOne();
        assertThat(rules.get("items").get(0).get("note").asString()).isEqualTo("Check the handles");

        String receipt = receivedAndPosted();
        assertAvailable(hammer, "24", "24", "0");
        assertAvailable(saw, "5", "0", "5");
        JsonNode list = json(ok(get(app, INSPECTIONS, admin)));
        assertThat(list.get("totalItems").asLong()).isOne();
        JsonNode inspection = json(ok(get(app, INSPECTIONS + "/" + list.get("items").get(0).get("id").asString(),
                admin)));
        assertThat(inspection.get("source").asString()).isEqualTo("procurement.goods-receipt");
        assertThat(inspection.get("sourceReference").asString()).isEqualTo("GR-00001");
        assertThat(inspection.get("sourceNote").asString()).startsWith("Received against PO-");
        assertThat(inspection.get("lines")).hasSize(1);
        JsonNode line = inspection.get("lines").get(0);
        assertThat(line.get("unit").get("code").asString()).isEqualTo("PCS");
        assertThat(line.get("quantity").decimalValue()).isEqualByComparingTo("24");

        // Posting again changes nothing: still one inspection.
        ok(call(app, "POST", RECEIPTS + "/" + receipt + "/post", admin, null));
        assertThat(json(ok(get(app, INSPECTIONS, admin))).get("totalItems").asLong()).isOne();

        JsonNode done = json(ok(decide(inspection.get("id").asString(), Map.of("note", "Four bent",
                "lines", List.of(decision(line, "RELEASE", "20"), decision(line, "SCRAP", "4"))))));
        assertThat(done.get("status").asString()).isEqualTo("DONE");
        assertAvailable(hammer, "20", "0", "20");

        // Without the rule, the next receipt is not inspected.
        ok(call(app, "PUT", RULES + hammer, admin, Map.of("inspectOnReceipt", false)));
        assertThat(json(ok(get(app, RULES.substring(0, RULES.length() - 1), admin))).get("totalItems").asLong()).isZero();
        receivedAndPosted();
        assertAvailable(hammer, "44", "0", "44");
        assertThat(json(ok(get(app, INSPECTIONS, admin))).get("totalItems").asLong()).isOne();
    }

    @Test
    void withoutQualityRulesAreIgnoredAndOnlyAllowedPeopleChangeThem() throws Exception {
        ok(call(app, "PUT", RULES + hammer, admin, Map.of("inspectOnReceipt", true)));
        ok(call(app, "POST", QUALITY_MODULE + "deactivate", admin, null));
        try {
            receivedAndPosted();
            assertAvailable(hammer, "24", "0", "24");
            assertProblem(get(app, RULES + hammer, admin), 403, "MODULE_INACTIVE");
        } finally {
            ok(call(app, "POST", QUALITY_MODULE + "activate", admin, null));
        }
        assertThat(json(ok(get(app, INSPECTIONS, admin))).get("totalItems").asLong()).isZero();

        assertProblem(call(app, "PUT", RULES + UUID.randomUUID(), admin, Map.of("inspectOnReceipt", true)), 404,
                "NOT_FOUND");
        assertProblem(call(app, "PUT", RULES + saw, admin, Map.of()), 400, "VALIDATION_FAILED");
        String reader = user(null, "quality.inspection.read");
        assertThat(json(ok(get(app, RULES + hammer, reader))).get("inspectOnReceipt").asBoolean()).isTrue();
        assertThat(call(app, "PUT", RULES + saw, reader, Map.of("inspectOnReceipt", true)).statusCode())
                .isEqualTo(403);
        UUID other = UUID.randomUUID();
        jdbc.sql("insert into organizations values (:id, :code, 'Other', true, now(), now())")
                .param("id", other).param("code", "other-" + other.toString().substring(0, 8)).update();
        String stranger = user(other, "quality.inspection.read", "quality.rule.manage");
        assertProblem(get(app, RULES + hammer, stranger), 404, "NOT_FOUND");
        assertProblem(call(app, "PUT", RULES + hammer, stranger, Map.of("inspectOnReceipt", false)), 404,
                "NOT_FOUND");
        assertThat(json(ok(get(app, RULES.substring(0, RULES.length() - 1), stranger))).get("totalItems").asLong()).isZero();
        assertThat(json(ok(get(app, RULES + hammer, admin))).get("inspectOnReceipt").asBoolean()).isTrue();
    }

    /** Orders 2 boxes of hammers and 5 saws, then receives and posts all of it. */
    private String receivedAndPosted() throws Exception {
        String order = id(created(ORDERS, Map.of("supplierId", acme, "warehouseId", main, "lines", List.of(
                Map.of("productId", hammer, "unitId", box, "quantity", "2", "unitPrice", "40"),
                Map.of("productId", saw, "unitId", pcs, "quantity", "5", "unitPrice", "10")))));
        ok(call(app, "POST", ORDERS + "/" + order + "/submit", admin, null));
        ok(call(app, "POST", ORDERS + "/" + order + "/approve", approver, null));
        ok(call(app, "POST", ORDERS + "/" + order + "/order", admin, null));
        String receipt = id(created(ORDERS + "/" + order + "/receipts", Map.of("lines", List.of(
                Map.of("orderLine", 1, "quantity", "2"), Map.of("orderLine", 2, "quantity", "5")))));
        ok(call(app, "POST", RECEIPTS + "/" + receipt + "/post", admin, null));
        return receipt;
    }

    private static Map<String, Object> decision(JsonNode line, String action, String quantity) {
        return Map.of("lineId", line.get("id").asString(), "from", "WAITING", "action", action,
                "quantity", new BigDecimal(quantity));
    }

    private static HttpResponse<String> decide(String id, Map<String, Object> body) throws Exception {
        return TestApi.send(TestApi.request(app, INSPECTIONS + "/" + id + "/decisions")
                .header("Authorization", "Bearer " + admin)
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .POST(HttpRequest.BodyPublishers.ofString(JsonMapper.builder().build().writeValueAsString(body))));
    }

    private void assertAvailable(String product, String onHand, String inspection, String available)
            throws Exception {
        JsonNode level = json(ok(get(app, "/api/v1/inventory/balances?warehouseId=" + main + "&productId=" + product,
                admin))).get("items").get(0);
        assertThat(level.get("onHand").decimalValue()).as("on hand").isEqualByComparingTo(onHand);
        assertThat(level.get("inspection").decimalValue()).as("inspection").isEqualByComparingTo(inspection);
        assertThat(level.get("available").decimalValue()).as("available").isEqualByComparingTo(available);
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
