package com.medusa.application;

import static com.medusa.application.TestApi.PASSWORD;
import static com.medusa.application.TestApi.assertProblem;
import static com.medusa.application.TestApi.call;
import static com.medusa.application.TestApi.get;
import static com.medusa.application.TestApi.json;
import static com.medusa.application.TestApi.token;
import static com.medusa.application.TestInstance.createRole;
import static org.assertj.core.api.Assertions.assertThat;

import com.medusa.modules.workflow.service.Deadlines;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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

/** Purchase orders approved through a published flow, and as before without one (V2 Phase 10, Step 4). */
@Testcontainers(disabledWithoutDocker = true)
class PurchaseOrderWorkflowIT {

    private static final String ORDERS = "/api/v1/procurement/purchase-orders/";
    private static final String FLOWS = "/api/v1/workflow/definitions";
    private static final String TASKS = "/api/v1/workflow/tasks";
    private static final String SUBJECT = "procurement.purchase-order";

    @Container
    static final PostgreSQLContainer POSTGRES = TestInstance.postgres();

    private static ConfigurableApplicationContext app;
    private static JdbcClient jdbc;
    private static String admin;
    private static String manager;
    private static String director;
    private static String clerk;

    private String pcs;
    private String hammer;
    private String main;
    private String acme;

    @BeforeAll
    static void start() throws Exception {
        app = TestInstance.startDevelopment(POSTGRES, "acme");
        jdbc = app.getBean(JdbcClient.class);
        admin = token(app);
        for (String module : List.of("medusa-warehouse", "medusa-inventory", "medusa-supplier", "medusa-procurement",
                "medusa-workflow")) {
            ok(call(app, "POST", "/api/v1/platform/modules/" + module + "/activate", admin, null));
        }
        // The approvers hold no procurement permission: the flow names them.
        String approverRole = createRole(app, "po-approver", "procurement.order.read");
        manager = user("manager", approverRole);
        director = user("director", createRole(app, "director-role", "procurement.order.read"));
        String clerkRole = createRole(app, "po-clerk", "procurement.order.manage");
        clerk = user("clerk", clerkRole, approverRole, createRole(app, "po-clerk-approve", "procurement.order.approve"));
    }

    @AfterAll
    static void stop() {
        if (app != null) {
            app.close();
        }
    }

    @BeforeEach
    void clean() throws Exception {
        jdbc.sql("truncate workflow_history, workflow_tasks, workflow_instances, workflow_definition_versions, workflow_definitions").update();
        jdbc.sql("update procurement_requisitions set purchase_order_id = null").update();
        jdbc.sql("""
                truncate procurement_goods_receipt_lines, procurement_goods_receipts,
                    procurement_purchase_order_lines, procurement_purchase_orders, procurement_requisition_lines,
                    procurement_requisitions, procurement_number_sequences, supplier_products, supplier_suppliers,
                    supplier_categories, inventory_stock_commands, inventory_stock_movements,
                    inventory_stock_balances, inventory_stock_reservations, inventory_stock_hold_changes,
                    inventory_stock_holds, inventory_stock_document_lines, inventory_stock_documents,
                    inventory_product_units, inventory_products, inventory_categories, inventory_units,
                    warehouse_warehouses""").update();
        pcs = id(created("/api/v1/inventory/units", Map.of("code", "PCS", "name", "Piece", "decimalPlaces", 0)));
        hammer = id(created("/api/v1/inventory/products", Map.of("code", "HAM", "name", "Hammer", "baseUnitId", pcs)));
        main = id(created("/api/v1/warehouse/warehouses", Map.of("code", "MAIN", "name", "Main warehouse")));
        acme = id(created("/api/v1/supplier/suppliers", Map.of("code", "ACME", "name", "Acme Tools")));
    }

    @Test
    void withoutAFlowOrdersAreApprovedAsBefore() throws Exception {
        String order = order(admin, "10");
        JsonNode submitted = json(ok(call(app, "POST", ORDERS + order + "/submit", admin, null)));
        assertThat(submitted.get("status").asString()).isEqualTo("SUBMITTED");
        assertThat(submitted.get("approvalId").isNull()).isTrue();
        assertThat(json(ok(call(app, "POST", ORDERS + order + "/approve", clerk, Map.of()))).get("status").asString())
                .isEqualTo("APPROVED");
        assertThat(jdbc.sql("select count(*) from workflow_instances").query(Long.class).single()).isZero();
    }

    @Test
    void ordersGoThroughThePublishedFlow() throws Exception {
        publish(List.of(
                step("manager", List.of(role("po-approver")), compare("total", "GE", 1000), null),
                step("director", List.of(person("director")), compare("total", "GE", 10000), null)));

        // 10 x 40 = 400: no step applies, so the flow approves it at once.
        String small = order(admin, "10");
        JsonNode approvedAtOnce = json(ok(call(app, "POST", ORDERS + small + "/submit", admin, null)));
        assertThat(approvedAtOnce.get("status").asString()).isEqualTo("APPROVED");
        assertThat(approvedAtOnce.get("decidedBy").isNull()).isTrue();
        assertThat(approvedAtOnce.get("decisionNote").asString()).contains("no step applies");
        assertThat(approvedAtOnce.get("approvalId").isNull()).isFalse();

        // 50 x 40 = 2000: the manager decides it; the old approve button is refused while the flow runs.
        String middle = order(admin, "50");
        assertThat(json(ok(call(app, "POST", ORDERS + middle + "/submit", admin, null))).get("status").asString())
                .isEqualTo("SUBMITTED");
        assertProblem(call(app, "POST", ORDERS + middle + "/approve", clerk, Map.of()), 409, "CONFLICT");
        JsonNode task = json(ok(get(app, TASKS, manager))).get("items").get(0);
        assertThat(task.get("reference").asString()).startsWith("PO-");
        assertThat(task.get("facts").get("total").decimalValue()).isEqualByComparingTo("2000");
        ok(call(app, "POST", TASKS + "/" + task.get("id").asString() + "/decision", manager,
                Map.of("decision", "APPROVE", "comment", "Within budget")));
        JsonNode approved = json(ok(get(app, ORDERS + middle, admin)));
        assertThat(approved.get("status").asString()).isEqualTo("APPROVED");
        assertThat(approved.get("decisionNote").asString()).isEqualTo("Within budget");
        assertThat(approved.get("decidedBy").asString())
                .isEqualTo(jdbc.sql("select id from users where username = 'manager'").query(String.class).single());
        ok(call(app, "POST", ORDERS + middle + "/order", admin, null));
        JsonNode history = json(ok(get(app, "/api/v1/workflow/approvals?subjectType=" + SUBJECT + "&subjectId=" + middle,
                manager)));
        assertThat(history.get("status").asString()).isEqualTo("APPROVED");
        assertThat(history.get("history").valueStream().map(item -> item.get("event").asString()))
                .contains("STARTED", "TASK_APPROVED", "APPROVED");
        assertThat(get(app, "/api/v1/workflow/approvals?subjectType=" + SUBJECT + "&subjectId=" + middle, director)
                .statusCode()).isEqualTo(204);

        // 500 x 40 = 20000: the manager, then the director, who rejects it.
        String big = order(admin, "500");
        ok(call(app, "POST", ORDERS + big + "/submit", admin, null));
        decideFirst(manager, "APPROVE", null);
        assertThat(json(ok(get(app, ORDERS + big, admin))).get("status").asString()).isEqualTo("SUBMITTED");
        decideFirst(director, "REJECT", "Split it into two orders");
        JsonNode rejected = json(ok(get(app, ORDERS + big, admin)));
        assertThat(rejected.get("status").asString()).isEqualTo("REJECTED");
        assertThat(rejected.get("decisionNote").asString()).isEqualTo("Split it into two orders");

        // Back to draft and submitted again: a second round. Cancelling the order withdraws it.
        ok(call(app, "POST", ORDERS + big + "/reopen", admin, null));
        ok(call(app, "POST", ORDERS + big + "/submit", admin, null));
        assertThat(jdbc.sql("select round from workflow_instances where status = 'RUNNING'").query(Integer.class)
                .single()).isEqualTo(2);
        ok(call(app, "POST", ORDERS + big + "/cancel", admin, null));
        assertThat(jdbc.sql("select count(*) from workflow_instances where status = 'RUNNING'").query(Long.class)
                .single()).isZero();
        assertThat(json(ok(get(app, TASKS, manager))).get("items")).isEmpty();
        assertThat(jdbc.sql("select action from audit_events where target = :target order by created_at")
                .param("target", "purchase-order:" + middle).query(String.class).list())
                .contains("procurement.order.submitted", "procurement.order.approved");
    }

    /** The flow names the clerk, but the clerk wrote the order: the order's own rule still refuses. */
    @Test
    void theOrdersOwnRulesStillApply() throws Exception {
        publish(List.of(step("manager", List.of(role("po-approver")), null, null)));
        String order = order(clerk, "10");
        ok(call(app, "POST", ORDERS + order + "/submit", admin, null));
        String task = json(ok(get(app, TASKS, clerk))).get("items").get(0).get("id").asString();
        assertProblem(call(app, "POST", TASKS + "/" + task + "/decision", clerk, Map.of("decision", "APPROVE")), 409,
                "CONFLICT");
        assertThat(jdbc.sql("select status from workflow_tasks").query(String.class).single()).isEqualTo("OPEN");
        assertThat(json(ok(get(app, ORDERS + order, admin))).get("status").asString()).isEqualTo("SUBMITTED");
        ok(call(app, "POST", TASKS + "/" + task + "/decision", manager, Map.of("decision", "APPROVE")));
        assertThat(json(ok(get(app, ORDERS + order, admin))).get("status").asString()).isEqualTo("APPROVED");
    }

    @Test
    void aLateOrderIsRejectedByTheFlow() throws Exception {
        publish(List.of(step("manager", List.of(role("po-approver")), null, Map.of("hours", 2, "action", "REJECT"))));
        String order = order(admin, "10");
        ok(call(app, "POST", ORDERS + order + "/submit", admin, null));
        assertThat(app.getBean(Deadlines.class).handleDue(Instant.now().plus(Duration.ofHours(3)))).isOne();
        JsonNode rejected = json(ok(get(app, ORDERS + order, admin)));
        assertThat(rejected.get("status").asString()).isEqualTo("REJECTED");
        assertThat(rejected.get("decidedBy").isNull()).isTrue();
        assertThat(rejected.get("decisionNote").asString()).isEqualTo("Not decided within 2 hours.");

        // Without the workflow module, a new order is approved as before.
        ok(call(app, "POST", "/api/v1/platform/modules/medusa-workflow/deactivate", admin, null));
        try {
            String next = order(admin, "10");
            assertThat(json(ok(call(app, "POST", ORDERS + next + "/submit", admin, null))).get("status").asString())
                    .isEqualTo("SUBMITTED");
            ok(call(app, "POST", ORDERS + next + "/approve", clerk, Map.of()));
        } finally {
            ok(call(app, "POST", "/api/v1/platform/modules/medusa-workflow/activate", admin, null));
        }
    }

    private void decideFirst(String token, String decision, String comment) throws Exception {
        String task = json(ok(get(app, TASKS, token))).get("items").get(0).get("id").asString();
        Map<String, Object> body = new HashMap<>(Map.of("decision", decision));
        if (comment != null) {
            body.put("comment", comment);
        }
        ok(call(app, "POST", TASKS + "/" + task + "/decision", token, body));
    }

    /** A draft order of hammers at 40 each. */
    private String order(String token, String quantity) throws Exception {
        return id(ok(call(app, "POST", "/api/v1/procurement/purchase-orders", token, Map.of("supplierId", acme,
                "warehouseId", main, "lines", List.of(Map.of("productId", hammer, "unitId", pcs, "quantity", quantity,
                        "unitPrice", "40")))), 201));
    }

    private static void publish(List<Map<String, Object>> steps) throws Exception {
        String id = json(ok(call(app, "POST", FLOWS, admin, Map.of("key", "purchase-orders", "name", "Purchase orders",
                "subjectType", SUBJECT, "steps", steps)), 201)).get("id").asString();
        ok(call(app, "POST", FLOWS + "/" + id + "/draft/publish", admin, Map.of("revision", 1)));
    }

    private static Map<String, Object> step(String key, List<Map<String, Object>> assignees,
            Map<String, Object> condition, Map<String, Object> deadline) {
        Map<String, Object> step = new HashMap<>(Map.of("key", key, "name", "Step " + key, "approval", "ANY",
                "assignees", assignees));
        if (condition != null) {
            step.put("condition", condition);
        }
        if (deadline != null) {
            step.put("deadline", deadline);
        }
        return step;
    }

    private static Map<String, Object> role(String code) {
        return Map.of("type", "ROLE", "value", code);
    }

    private static Map<String, Object> person(String username) {
        return Map.of("type", "USER", "value", username);
    }

    private static Map<String, Object> compare(String fact, String operator, Object value) {
        return Map.of("fact", fact, "operator", operator, "value", value);
    }

    private static String user(String name, String... roleIds) throws Exception {
        String id = id(ok(call(app, "POST", "/api/v1/platform/users", admin,
                Map.of("username", name, "email", name + "@example.com", "password", PASSWORD)), 201));
        ok(call(app, "PUT", "/api/v1/platform/users/" + id + "/roles", admin,
                Map.of("roleIds", new ArrayList<>(List.of(roleIds)))));
        return token(app, name);
    }

    private static HttpResponse<String> created(String path, Map<String, Object> body) throws Exception {
        return ok(call(app, "POST", path, admin, body), 201);
    }

    private static String id(HttpResponse<String> response) {
        return json(response).get("id").asString();
    }

    private static HttpResponse<String> ok(HttpResponse<String> response) {
        return ok(response, 200);
    }

    private static HttpResponse<String> ok(HttpResponse<String> response, int status) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        return response;
    }
}
