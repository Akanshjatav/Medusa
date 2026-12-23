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

/** Purchase requisitions and purchase orders, and their approval (V2 Phase 7, Step 3). */
@Testcontainers(disabledWithoutDocker = true)
class ProcurementModuleIT {

    private static final String REQUISITIONS = "/api/v1/procurement/requisitions";
    private static final String ORDERS = "/api/v1/procurement/purchase-orders";
    private static final String READ = "procurement.order.read";
    private static final String APPROVE = "procurement.order.approve";
    private static final String MANAGE = "procurement.order.manage";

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
                truncate procurement_goods_receipt_lines, procurement_goods_receipts, procurement_purchase_order_lines,
                    procurement_purchase_orders, procurement_requisition_lines,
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
    void aRequisitionIsApprovedBySomeoneElseAndBecomesADraftOrder() throws Exception {
        JsonNode requisition = json(created(REQUISITIONS, Map.of("warehouseId", main, "neededBy", "2027-01-15",
                "lines", List.of(line(hammer, box, "2"), line(saw, pcs, "5")))));
        String id = requisition.get("id").asString();
        assertThat(requisition.get("number").asString()).isEqualTo("PR-00001");
        assertThat(requisition.get("status").asString()).isEqualTo("DRAFT");
        assertThat(requisition.get("warehouse").get("code").asString()).isEqualTo("MAIN");
        assertThat(requisition.get("lines").get(0).get("unit").get("code").asString()).isEqualTo("BOX");

        assertProblem(call(app, "POST", REQUISITIONS + "/" + id + "/approve", approver, null), 409, "CONFLICT");
        assertThat(status(ok(call(app, "POST", REQUISITIONS + "/" + id + "/submit", admin, null)))).isEqualTo("SUBMITTED");
        assertProblem(call(app, "PUT", REQUISITIONS + "/" + id, admin, Map.of("warehouseId", main,
                "lines", List.of(line(saw, pcs, "1")))), 409, "CONFLICT");

        HttpResponse<String> own = call(app, "POST", REQUISITIONS + "/" + id + "/approve", admin, null);
        assertProblem(own, 409, "CONFLICT");
        assertThat(own.body()).contains("Someone other than its author or submitter");
        assertProblem(call(app, "POST", REQUISITIONS + "/" + id + "/reject", approver, Map.of("note", " ")),
                422, "UNPROCESSABLE_CONTENT");
        assertProblem(call(app, "POST", REQUISITIONS + "/" + id + "/order", admin, Map.of("supplierId", acme)),
                409, "CONFLICT");

        JsonNode approved = json(ok(call(app, "POST", REQUISITIONS + "/" + id + "/approve", approver,
                Map.of("note", "Fine"))));
        assertThat(approved.get("status").asString()).isEqualTo("APPROVED");
        assertThat(approved.get("decisionNote").asString()).isEqualTo("Fine");
        assertThat(approved.get("decidedBy").asString()).isNotEqualTo(approved.get("createdBy").asString());

        JsonNode order = json(created(REQUISITIONS + "/" + id + "/order", Map.of("supplierId", acme)));
        assertThat(order.get("number").asString()).isEqualTo("PO-00001");
        assertThat(order.get("status").asString()).isEqualTo("DRAFT");
        assertThat(order.get("currency").asString()).isEqualTo("INR");
        assertThat(order.get("supplier").get("code").asString()).isEqualTo("ACME");
        assertThat(order.get("warehouse").get("code").asString()).isEqualTo("MAIN");
        assertThat(order.get("requisition").get("number").asString()).isEqualTo("PR-00001");
        assertThat(order.get("lines")).hasSize(2);
        assertThat(order.get("lines").get(0).get("quantity").decimalValue()).isEqualByComparingTo("2");
        assertThat(order.get("lines").get(0).get("unitPrice").isNull()).isTrue();

        JsonNode ordered = json(ok(get(app, REQUISITIONS + "/" + id, admin)));
        assertThat(ordered.get("status").asString()).isEqualTo("ORDERED");
        assertThat(ordered.get("purchaseOrder").get("number").asString()).isEqualTo("PO-00001");
        assertProblem(call(app, "POST", REQUISITIONS + "/" + id + "/cancel", admin, null), 409, "CONFLICT");

        String second = id(created(REQUISITIONS, Map.of("warehouseId", main, "lines", List.of(line(saw, pcs, "1")))));
        ok(call(app, "POST", REQUISITIONS + "/" + second + "/submit", admin, null));
        JsonNode rejected = json(ok(call(app, "POST", REQUISITIONS + "/" + second + "/reject", approver,
                Map.of("note", "Not needed"))));
        assertThat(rejected.get("status").asString()).isEqualTo("REJECTED");
        assertThat(status(ok(call(app, "POST", REQUISITIONS + "/" + second + "/reopen", admin, null)))).isEqualTo("DRAFT");
        assertThat(status(ok(call(app, "POST", REQUISITIONS + "/" + second + "/cancel", admin, null))))
                .isEqualTo("CANCELLED");

        assertThat(items(REQUISITIONS)).containsExactly("PR-00002", "PR-00001");
        assertThat(items(REQUISITIONS + "?status=ORDERED")).containsExactly("PR-00001");
        assertThat(items(REQUISITIONS + "?search=0002")).containsExactly("PR-00002");
        assertThat(jdbc.sql("select action from audit_events where action like 'procurement.%'")
                .query(String.class).list()).containsExactlyInAnyOrder("procurement.requisition.created",
                        "procurement.requisition.submitted", "procurement.requisition.approved",
                        "procurement.order.created", "procurement.requisition.ordered",
                        "procurement.requisition.created", "procurement.requisition.submitted",
                        "procurement.requisition.rejected", "procurement.requisition.reopened",
                        "procurement.requisition.cancelled");
    }

    @Test
    void anOrderGoesFromDraftToClosedWithoutChangingStock() throws Exception {
        Map<String, Object> request = new HashMap<>(Map.of("supplierId", acme, "warehouseId", main,
                "currency", "eur", "supplierReference", "Quote 77", "lines",
                List.of(priced(hammer, box, "3", "40.005"), line(saw, pcs, "2"))));
        JsonNode order = json(created(ORDERS, request));
        String id = order.get("id").asString();
        assertThat(order.get("currency").asString()).isEqualTo("EUR");
        assertThat(order.get("total").decimalValue()).isEqualByComparingTo("120.02");
        assertThat(order.get("lines").get(0).get("lineTotal").decimalValue()).isEqualByComparingTo("120.02");
        assertThat(order.get("lines").get(1).get("lineTotal").isNull()).isTrue();

        HttpResponse<String> unpriced = call(app, "POST", ORDERS + "/" + id + "/submit", admin, null);
        assertProblem(unpriced, 422, "UNPROCESSABLE_CONTENT");
        assertThat(unpriced.body()).contains("Line 2: enter a price before submitting.");
        request.put("lines", List.of(priced(hammer, box, "3", "40"), priced(saw, pcs, "2", "15.5")));
        JsonNode changed = json(ok(call(app, "PUT", ORDERS + "/" + id, admin, request)));
        assertThat(changed.get("total").decimalValue()).isEqualByComparingTo("151.00");
        assertThat(changed.get("number").asString()).isEqualTo("PO-00001");

        assertThat(status(ok(call(app, "POST", ORDERS + "/" + id + "/submit", admin, null)))).isEqualTo("SUBMITTED");
        assertProblem(call(app, "PUT", ORDERS + "/" + id, admin, request), 409, "CONFLICT");
        assertProblem(call(app, "POST", ORDERS + "/" + id + "/order", admin, null), 409, "CONFLICT");
        assertProblem(call(app, "POST", ORDERS + "/" + id + "/approve", admin, null), 409, "CONFLICT");
        String manager = user(null, READ, MANAGE);
        assertThat(call(app, "POST", ORDERS + "/" + id + "/approve", manager, null).statusCode()).isEqualTo(403);
        assertThat(status(ok(call(app, "POST", ORDERS + "/" + id + "/approve", approver, null)))).isEqualTo("APPROVED");
        assertProblem(call(app, "POST", ORDERS + "/" + id + "/approve", approver, null), 409, "CONFLICT");

        JsonNode sent = json(ok(call(app, "POST", ORDERS + "/" + id + "/order", manager, null)));
        assertThat(sent.get("status").asString()).isEqualTo("ORDERED");
        assertThat(sent.get("orderedAt").isNull()).isFalse();
        assertProblem(call(app, "POST", ORDERS + "/" + id + "/reopen", admin, null), 409, "CONFLICT");
        assertThat(status(ok(call(app, "POST", ORDERS + "/" + id + "/close", admin, null)))).isEqualTo("CLOSED");
        assertProblem(call(app, "POST", ORDERS + "/" + id + "/cancel", admin, null), 409, "CONFLICT");

        String rejected = id(created(ORDERS, request));
        ok(call(app, "POST", ORDERS + "/" + rejected + "/submit", admin, null));
        ok(call(app, "POST", ORDERS + "/" + rejected + "/reject", approver, Map.of("note", "Too expensive")));
        assertThat(status(ok(call(app, "POST", ORDERS + "/" + rejected + "/reopen", admin, null)))).isEqualTo("DRAFT");
        assertThat(status(ok(call(app, "POST", ORDERS + "/" + rejected + "/cancel", admin, null)))).isEqualTo("CANCELLED");

        assertThat(items(ORDERS)).containsExactly("PO-00002", "PO-00001");
        assertThat(items(ORDERS + "?search=quote")).containsExactly("PO-00002", "PO-00001");
        assertThat(items(ORDERS + "?status=CLOSED&supplierId=" + acme)).containsExactly("PO-00001");
        assertThat(jdbc.sql("select count(*) from inventory_stock_documents").query(Long.class).single()).isZero();
        assertThat(jdbc.sql("select count(*) from inventory_stock_movements").query(Long.class).single()).isZero();
        assertThat(jdbc.sql("select count(*) from inventory_stock_balances").query(Long.class).single()).isZero();
    }

    @Test
    void ordersUseOnlyActiveSuppliersWarehousesAndProductsInAllowedUnits() throws Exception {
        Map<String, Object> request = new HashMap<>(Map.of("supplierId", acme, "warehouseId", main,
                "lines", List.of(priced(saw, pcs, "1.5", "10"))));
        assertThat(refusal(ORDERS, request)).contains("Line 1: a quantity in PCS may have at most 0 decimals.");
        request.put("lines", List.of(priced(saw, box, "1", "10")));
        assertThat(refusal(ORDERS, request)).contains("Line 1: product SAW is not counted in that unit.");
        request.put("lines", List.of(priced(UUID.randomUUID().toString(), pcs, "1", "10")));
        assertThat(refusal(ORDERS, request)).contains("Line 1: the product does not exist.");
        request.put("lines", List.of(priced(saw, pcs, "1", "10")));
        request.put("currency", "XYZ");
        assertThat(refusal(ORDERS, request)).contains("There is no currency XYZ.");
        request.remove("currency");
        request.put("supplierId", UUID.randomUUID().toString());
        assertThat(refusal(ORDERS, request)).contains("There is no such supplier.");
        request.put("supplierId", acme);
        assertThat(call(app, "POST", ORDERS, admin, Map.of("supplierId", acme, "warehouseId", main,
                "lines", List.of())).statusCode()).isEqualTo(400);

        String id = id(created(ORDERS, request));
        ok(call(app, "POST", "/api/v1/supplier/suppliers/" + acme + "/deactivate", admin, null));
        assertThat(refusal(ORDERS + "/" + id + "/submit", null)).contains("The supplier is inactive.");
        ok(call(app, "POST", "/api/v1/supplier/suppliers/" + acme + "/activate", admin, null));
        ok(call(app, "POST", "/api/v1/inventory/products/" + saw + "/deactivate", admin, null));
        assertThat(refusal(ORDERS + "/" + id + "/submit", null)).contains("Line 1: product SAW is inactive.");
        ok(call(app, "POST", "/api/v1/inventory/products/" + saw + "/activate", admin, null));
        ok(call(app, "POST", "/api/v1/warehouse/warehouses/" + main + "/deactivate", admin, null));
        assertThat(refusal(REQUISITIONS, Map.of("warehouseId", main, "lines", List.of(line(saw, pcs, "1")))))
                .contains("The warehouse is inactive.");
        ok(call(app, "POST", "/api/v1/warehouse/warehouses/" + main + "/activate", admin, null));
        assertThat(status(ok(call(app, "POST", ORDERS + "/" + id + "/submit", admin, null)))).isEqualTo("SUBMITTED");
    }

    @Test
    void otherOrganizationsSeeNothingAndAnInactiveModuleRefuses() throws Exception {
        String id = id(created(ORDERS, Map.of("supplierId", acme, "warehouseId", main,
                "lines", List.of(priced(saw, pcs, "1", "10")))));
        String requisition = id(created(REQUISITIONS, Map.of("warehouseId", main, "lines", List.of(line(saw, pcs, "1")))));

        UUID other = otherOrganization();
        String stranger = user(other, READ, MANAGE, APPROVE, "procurement.requisition.manage");
        assertProblem(get(app, ORDERS + "/" + id, stranger), 404, "NOT_FOUND");
        assertProblem(get(app, REQUISITIONS + "/" + requisition, stranger), 404, "NOT_FOUND");
        assertProblem(call(app, "POST", ORDERS + "/" + id + "/cancel", stranger, null), 404, "NOT_FOUND");
        assertThat(json(ok(get(app, ORDERS, stranger))).get("totalItems").asLong()).isZero();
        assertThat(refusal(ORDERS, Map.of("supplierId", acme, "warehouseId", main,
                "lines", List.of(priced(saw, pcs, "1", "10"))), stranger)).contains("There is no such supplier.");
        String reader = user(null, READ);
        assertThat(call(app, "POST", ORDERS + "/" + id + "/submit", reader, null).statusCode()).isEqualTo(403);
        assertThat(call(app, "POST", REQUISITIONS, reader, Map.of("warehouseId", main,
                "lines", List.of(line(saw, pcs, "1")))).statusCode()).isEqualTo(403);

        ok(call(app, "POST", "/api/v1/platform/modules/medusa-procurement/deactivate", admin, null));
        try {
            assertProblem(get(app, ORDERS + "/" + id, admin), 403, "MODULE_INACTIVE");
            assertProblem(call(app, "POST", REQUISITIONS + "/" + requisition + "/submit", admin, null), 403,
                    "MODULE_INACTIVE");
        } finally {
            ok(call(app, "POST", "/api/v1/platform/modules/medusa-procurement/activate", admin, null));
        }
        assertProblem(call(app, "POST", "/api/v1/platform/modules/medusa-supplier/deactivate", admin, null), 409,
                "MODULE_HAS_ACTIVE_DEPENDENTS");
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
