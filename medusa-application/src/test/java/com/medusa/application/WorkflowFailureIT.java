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

/**
 * Approvals and rules when something breaks half-way, when a module is switched off, and when a rule
 * or flow tries to be more than a comparison (V2 Phase 10, Step 8). An order and its approval are kept
 * together or not at all.
 */
@Testcontainers(disabledWithoutDocker = true)
class WorkflowFailureIT {

    /** The writes of submitting an order that a flow approves. */
    private static final List<String> SUBMIT_POINTS = List.of(
            "insert on workflow_instances", "insert on workflow_tasks", "insert on workflow_history",
            "update on procurement_purchase_orders", "insert on audit_events",
            "commit on procurement_purchase_orders");

    /** The writes of the decision that approves the order. */
    private static final List<String> DECISION_POINTS = List.of(
            "update on workflow_tasks", "insert on workflow_history", "update on workflow_instances",
            "update on procurement_purchase_orders", "insert on audit_events", "commit on workflow_tasks");

    /** The writes of an escalation. */
    private static final List<String> ESCALATION_POINTS = List.of(
            "update on workflow_tasks", "insert on workflow_tasks", "insert on workflow_history",
            "commit on workflow_tasks");

    private static final List<String> TABLES = List.of("workflow_instances", "workflow_tasks", "workflow_history",
            "procurement_purchase_orders", "audit_events");

    private static final String ORDERS = "/api/v1/procurement/purchase-orders/";
    private static final String FLOWS = "/api/v1/workflow/definitions";
    private static final String TASKS = "/api/v1/workflow/tasks";
    private static final String RULES = "/api/v1/rules";
    private static final String SUBJECT = "procurement.purchase-order";
    private static final String SUBMIT = "procurement.purchase-order.submit";

    @Container
    static final PostgreSQLContainer POSTGRES = TestInstance.postgres();

    private static ConfigurableApplicationContext app;
    private static JdbcClient jdbc;
    private static String admin;
    private static String manager;
    private static String director;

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
                "medusa-workflow", "medusa-rules")) {
            ok(call(app, "POST", "/api/v1/platform/modules/" + module + "/activate", admin, null));
        }
        manager = user("manager", createRole(app, "po-approver", "procurement.order.read"));
        director = user("director", createRole(app, "director-role", "procurement.order.read"));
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
    void clean() throws Exception {
        jdbc.sql("truncate workflow_history, workflow_tasks, workflow_instances, workflow_definition_versions, workflow_definitions").update();
        jdbc.sql("truncate rules_rule_history, rules_rules").update();
        jdbc.sql("update procurement_requisitions set purchase_order_id = null").update();
        jdbc.sql("""
                truncate procurement_goods_receipt_lines, procurement_goods_receipts,
                    procurement_purchase_order_lines, procurement_purchase_orders, procurement_requisition_lines,
                    procurement_requisitions, procurement_number_sequences, supplier_products, supplier_suppliers,
                    supplier_categories, inventory_stock_commands, inventory_stock_movements,
                    inventory_stock_balances, inventory_stock_reservations, inventory_stock_hold_changes,
                    inventory_stock_holds, inventory_stock_document_lines, inventory_stock_documents,
                    inventory_product_units, inventory_products, inventory_categories, inventory_units,
                    warehouse_warehouses, audit_events""").update();
        pcs = id(created("/api/v1/inventory/units", Map.of("code", "PCS", "name", "Piece", "decimalPlaces", 0)));
        hammer = id(created("/api/v1/inventory/products", Map.of("code", "HAM", "name", "Hammer", "baseUnitId", pcs)));
        main = id(created("/api/v1/warehouse/warehouses", Map.of("code", "MAIN", "name", "Main warehouse")));
        acme = id(created("/api/v1/supplier/suppliers", Map.of("code", "ACME", "name", "Acme Tools")));
        // One step for the managers, escalated to the director after two hours.
        String flow = id(created(FLOWS, Map.of("key", "purchase-orders", "name", "Purchase orders", "subjectType",
                SUBJECT, "steps", List.of(Map.of("key", "manager", "name", "Manager", "approval", "ANY",
                        "assignees", List.of(Map.of("type", "ROLE", "value", "po-approver")),
                        "deadline", Map.of("hours", 2, "action", "ESCALATE",
                                "escalateTo", Map.of("type", "USER", "value", "director")))))));
        ok(call(app, "POST", FLOWS + "/" + flow + "/draft/publish", admin, Map.of("revision", 1)));
        // A rule that is checked at each submit and never applies to these orders.
        String rule = id(created(RULES, Map.of("key", "huge", "name", "Huge orders", "point", SUBMIT, "priority", 10,
                "condition", Map.of("fact", "total", "operator", "GT", "value", 1_000_000), "action", "REFUSE",
                "message", "Too big.")));
        ok(call(app, "POST", RULES + "/" + rule + "/activate", admin, null));
    }

    @AfterEach
    void nothingBrokenIsLeftBehind() {
        SUBMIT_POINTS.forEach(WorkflowFailureIT::heal);
        DECISION_POINTS.forEach(WorkflowFailureIT::heal);
        ESCALATION_POINTS.forEach(WorkflowFailureIT::heal);
    }

    @Test
    void aFailureAtAnyWriteOfASubmitLeavesTheOrderInDraftAndTheSameSubmitWorksLater() throws Exception {
        int submitted = 0;
        for (String point : SUBMIT_POINTS) {
            String order = order("10");
            String before = snapshot();
            breakAt(point);
            HttpResponse<String> failed = call(app, "POST", ORDERS + order + "/submit", admin, null);
            assertThat(failed.statusCode()).as(point + ": " + failed.body()).isEqualTo(500);
            assertThat(failed.body()).doesNotContain("injected").doesNotContain("workflow_");
            assertThat(snapshot()).as(point).isEqualTo(before);

            heal(point);
            JsonNode done = json(ok(call(app, "POST", ORDERS + order + "/submit", admin, null)));
            assertThat(done.get("status").asString()).isEqualTo("SUBMITTED");
            assertThat(done.get("approvalId").isNull()).isFalse();
            assertProblem(call(app, "POST", ORDERS + order + "/submit", admin, null), 409, "CONFLICT");
            submitted++;
            assertThat(count("workflow_instances")).as(point).isEqualTo(submitted);
            assertThat(count("workflow_tasks where status = 'OPEN'")).as(point).isEqualTo(submitted);
        }
        assertEverythingAgrees();
    }

    @Test
    void aFailureAtAnyWriteOfADecisionChangesNothingAndTheSameDecisionWorksOnce() throws Exception {
        int approved = 0;
        for (String point : DECISION_POINTS) {
            String order = order("10");
            ok(call(app, "POST", ORDERS + order + "/submit", admin, null));
            String task = openTaskOf(order);
            String before = snapshot();
            breakAt(point);
            HttpResponse<String> failed = approve(task);
            assertThat(failed.statusCode()).as(point + ": " + failed.body()).isEqualTo(500);
            assertThat(failed.body()).doesNotContain("injected").doesNotContain("workflow_");
            assertThat(snapshot()).as(point).isEqualTo(before);

            heal(point);
            ok(approve(task));
            String decided = snapshot();
            // Sent again, as after a lost answer: the same approval comes back and nothing changes.
            assertThat(json(ok(approve(task))).get("status").asString()).isEqualTo("APPROVED");
            assertThat(snapshot()).as(point).isEqualTo(decided);
            approved++;
            assertThat(json(ok(get(app, ORDERS + order, admin))).get("status").asString()).as(point)
                    .isEqualTo("APPROVED");
            assertThat(count("workflow_instances where status = 'APPROVED'")).as(point).isEqualTo(approved);
            assertThat(count("audit_events where action = 'procurement.order.approved'")).as(point)
                    .isEqualTo(approved);
        }
        assertEverythingAgrees();
    }

    @Test
    void aFailureAtAnyWriteOfAnEscalationIsTriedAgainAndEscalatesOnce() throws Exception {
        Deadlines deadlines = app.getBean(Deadlines.class);
        Instant late = Instant.now().plus(Duration.ofHours(3));
        int escalated = 0;
        for (String point : ESCALATION_POINTS) {
            String order = order("10");
            ok(call(app, "POST", ORDERS + order + "/submit", admin, null));
            String before = snapshot();
            breakAt(point);
            assertThat(deadlines.handleDue(late)).as(point).isZero();
            assertThat(snapshot()).as(point).isEqualTo(before);

            heal(point);
            assertThat(deadlines.handleDue(late)).as(point).isOne();
            assertThat(deadlines.handleDue(late)).as(point).isZero();
            escalated++;
            assertThat(json(ok(get(app, TASKS, director))).get("totalItems").asInt()).as(point).isEqualTo(escalated);
        }
        // The director's approval decides each order; the managers' tasks are closed.
        for (JsonNode task : json(ok(get(app, TASKS, director))).get("items")) {
            ok(approve(task.get("id").asString(), director));
        }
        assertThat(count("procurement_purchase_orders where status = 'APPROVED'")).isEqualTo(escalated);
        assertThat(json(ok(get(app, TASKS, manager))).get("totalItems").asInt()).isZero();
        assertEverythingAgrees();
    }

    /**
     * The workflow module switched off while an approval runs: its pages and the deadline check stop,
     * the order cannot be approved past it, and cancelling the order still withdraws the approval.
     */
    @Test
    void aSwitchedOffWorkflowHoldsItsApprovalsUntilItIsBack() throws Exception {
        String waiting = order("10");
        ok(call(app, "POST", ORDERS + waiting + "/submit", admin, null));
        String cancelled = order("20");
        ok(call(app, "POST", ORDERS + cancelled + "/submit", admin, null));
        String task = openTaskOf(waiting);

        ok(call(app, "POST", "/api/v1/platform/modules/medusa-workflow/deactivate", admin, null));
        try {
            assertProblem(get(app, TASKS, manager), 403, "MODULE_INACTIVE");
            assertProblem(approve(task), 403, "MODULE_INACTIVE");
            assertThat(app.getBean(Deadlines.class).handleDue(Instant.now().plus(Duration.ofHours(3)))).isZero();
            assertProblem(call(app, "POST", ORDERS + waiting + "/approve", admin, Map.of()), 409, "CONFLICT");
            ok(call(app, "POST", ORDERS + cancelled + "/cancel", admin, null));
            assertThat(json(ok(get(app, ORDERS + waiting, admin))).get("status").asString()).isEqualTo("SUBMITTED");
        } finally {
            ok(call(app, "POST", "/api/v1/platform/modules/medusa-workflow/activate", admin, null));
        }
        assertThat(json(ok(get(app, TASKS, manager))).get("totalItems").asInt()).isOne();
        ok(approve(task));
        assertThat(json(ok(get(app, ORDERS + waiting, admin))).get("status").asString()).isEqualTo("APPROVED");
        assertThat(json(ok(get(app, ORDERS + cancelled, admin))).get("status").asString()).isEqualTo("CANCELLED");
        assertEverythingAgrees();
    }

    /** Conditions only compare: text that looks like code is a value, and nesting has a limit. */
    @Test
    void rulesAndFlowsOnlyCompare() throws Exception {
        String sneaky = "'); drop table rules_rules; --";
        String rule = id(created(RULES, Map.of("key", "sneaky", "name", "Sneaky", "point", SUBMIT, "priority", 20,
                "condition", Map.of("fact", "currency", "operator", "IN", "value", List.of(sneaky, "${7*7}")),
                "action", "REFUSE", "message", "Refused.")));
        ok(call(app, "POST", RULES + "/" + rule + "/activate", admin, null));
        JsonNode trial = json(ok(call(app, "POST", RULES + "/" + rule + "/try", admin,
                Map.of("facts", Map.of("currency", sneaky)))));
        assertThat(trial.get("matches").asBoolean()).isTrue();
        String order = order("10");
        ok(call(app, "POST", ORDERS + order + "/submit", admin, null));
        assertThat(count("rules_rules")).isEqualTo(2);

        Map<String, Object> deepest = Map.of("all", List.of(Map.of("any", List.of(
                Map.of("fact", "total", "operator", "GT", "value", 1))))); // groups at two levels: allowed
        Map<String, Object> tooDeep = Map.of("all", List.of(Map.of("any", List.of(Map.of("all", List.of(
                Map.of("fact", "total", "operator", "GT", "value", 1)))))));
        created(RULES, Map.of("key", "deep", "name", "Deep", "point", SUBMIT, "priority", 30, "condition", deepest,
                "action", "REFUSE", "message", "Refused."));
        assertProblem(call(app, "POST", RULES, admin, Map.of("key", "deeper", "name", "Deeper", "point", SUBMIT,
                "priority", 40, "condition", tooDeep, "action", "REFUSE", "message", "Refused.")), 422,
                "UNPROCESSABLE_CONTENT");
        List<Map<String, Object>> many = new ArrayList<>();
        for (int i = 0; i < 21; i++) {
            many.add(Map.of("fact", "total", "operator", "GT", "value", i));
        }
        assertProblem(call(app, "POST", RULES, admin, Map.of("key", "many", "name", "Many", "point", SUBMIT,
                "priority", 40, "condition", Map.of("any", many), "action", "REFUSE", "message", "Refused.")), 422,
                "UNPROCESSABLE_CONTENT");

        String flow = json(ok(get(app, FLOWS, admin))).get("items").get(0).get("id").asString();
        Map<String, Object> step = new HashMap<>(Map.of("key", "manager", "name", "Manager", "approval", "ANY",
                "assignees", List.of(Map.of("type", "ROLE", "value", "po-approver")), "condition", tooDeep));
        assertProblem(call(app, "PUT", FLOWS + "/" + flow + "/draft", admin, Map.of("steps", List.of(step))), 422,
                "UNPROCESSABLE_CONTENT");
        step.put("condition", deepest);
        ok(call(app, "PUT", FLOWS + "/" + flow + "/draft", admin, Map.of("steps", List.of(step))));
    }

    /** Each order and its latest approval agree, and no approval runs for an order that is not submitted. */
    private static void assertEverythingAgrees() {
        assertThat(jdbc.sql("""
                select count(*) from procurement_purchase_orders o
                join lateral (select i.status from workflow_instances i
                        where i.subject_id = o.id order by i.round desc limit 1) latest on true
                where (o.status = 'SUBMITTED') <> (latest.status = 'RUNNING')
                   or (o.status = 'APPROVED') <> (latest.status = 'APPROVED')""").query(Long.class).single())
                .isZero();
        assertThat(jdbc.sql("""
                select count(*) from workflow_tasks t join workflow_instances i on i.id = t.instance_id
                where t.status = 'OPEN' and i.status <> 'RUNNING'""").query(Long.class).single()).isZero();
    }

    private String openTaskOf(String order) throws Exception {
        return jdbc.sql("""
                select t.id from workflow_tasks t join workflow_instances i on i.id = t.instance_id
                where i.subject_id = cast(:order as uuid) and t.status = 'OPEN'""")
                .param("order", order).query(String.class).single();
    }

    private static HttpResponse<String> approve(String task) throws Exception {
        return approve(task, manager);
    }

    private static HttpResponse<String> approve(String task, String token) throws Exception {
        return call(app, "POST", TASKS + "/" + task + "/decision", token, Map.of("decision", "APPROVE"));
    }

    private static long count(String from) {
        return jdbc.sql("select count(*) from " + from).query(Long.class).single();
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

    /** A draft order of hammers at 40 each. */
    private String order(String quantity) throws Exception {
        return id(created("/api/v1/procurement/purchase-orders", Map.of("supplierId", acme, "warehouseId", main,
                "lines", List.of(Map.of("productId", hammer, "unitId", pcs, "quantity", quantity, "unitPrice", "40")))));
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
