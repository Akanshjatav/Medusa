package com.medusa.application;

import static com.medusa.application.TestApi.PASSWORD;
import static com.medusa.application.TestApi.assertProblem;
import static com.medusa.application.TestApi.call;
import static com.medusa.application.TestApi.get;
import static com.medusa.application.TestApi.json;
import static com.medusa.application.TestApi.token;
import static com.medusa.application.TestInstance.createRole;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.medusa.modules.rules.api.BusinessRules;
import com.medusa.modules.rules.api.RuleActionType;
import com.medusa.modules.rules.api.RuleOutcome;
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

/** Business rules: managing them, and procurement checking them (V2 Phase 10, Step 5). */
@Testcontainers(disabledWithoutDocker = true)
class BusinessRulesIT {

    private static final String RULES = "/api/v1/rules";
    private static final String ORDERS = "/api/v1/procurement/purchase-orders/";
    private static final String SUBMIT = "procurement.purchase-order.submit";
    private static final String APPROVE = "procurement.purchase-order.approve";

    @Container
    static final PostgreSQLContainer POSTGRES = TestInstance.postgres();

    private static ConfigurableApplicationContext app;
    private static JdbcClient jdbc;
    private static String admin;
    private static String approver;
    private static String finance;
    private static String reader;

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
        String approve = createRole(app, "po-approve", "procurement.order.approve");
        approver = user("approver", approve);
        finance = user("finance", approve, createRole(app, "finance", "procurement.order.read"));
        reader = user("reader", createRole(app, "order-reader", "procurement.order.read"));
    }

    @AfterAll
    static void stop() {
        if (app != null) {
            app.close();
        }
    }

    @BeforeEach
    void clean() throws Exception {
        jdbc.sql("delete from rules_rules").update();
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
    void rulesAreManagedSwitchedOffAndKeepTheirHistory() throws Exception {
        JsonNode points = json(ok(get(app, RULES + "/points", admin)));
        assertThat(points.valueStream().map(point -> point.get("key").asString())).contains(SUBMIT, APPROVE);

        // What a point does not offer, a fact it does not have, a role that does not exist.
        assertProblem(call(app, "POST", RULES, admin, rule("ask", SUBMIT, 10, null, "REQUIRE_ROLE", "finance")), 422,
                "UNPROCESSABLE_CONTENT");
        assertProblem(call(app, "POST", RULES, admin, rule("odd", SUBMIT, 10, compare("weight", "GT", 5), "REFUSE",
                null)), 422, "UNPROCESSABLE_CONTENT");
        assertProblem(call(app, "POST", RULES, admin, rule("text", SUBMIT, 10, compare("total", "GT", "a lot"),
                "REFUSE", null)), 422, "UNPROCESSABLE_CONTENT");
        assertProblem(call(app, "POST", RULES, admin, rule("ghost", APPROVE, 10, null, "REQUIRE_ROLE", "nobody")), 422,
                "UNPROCESSABLE_CONTENT");
        assertProblem(call(app, "POST", RULES, admin, rule("nowhere", "sales.order.submit", 10, null, "REFUSE", null)),
                422, "UNPROCESSABLE_CONTENT");
        assertProblem(call(app, "POST", RULES, reader, rule("mine", SUBMIT, 10, null, "REFUSE", null)), 403,
                "ACCESS_DENIED");

        JsonNode made = json(ok(call(app, "POST", RULES, admin, rule("big-orders", SUBMIT, 10,
                compare("total", "GT", "5000"), "REFUSE", null)), 201));
        String id = made.get("id").asString();
        assertThat(made.get("active").asBoolean()).isFalse();
        assertThat(made.get("condition").get("value").decimalValue()).isEqualByComparingTo("5000");
        assertProblem(call(app, "POST", RULES, admin, rule("big-orders", SUBMIT, 20, null, "REFUSE", null)), 409,
                "CONFLICT");

        ok(call(app, "PUT", RULES + "/" + id, admin, update(10, Map.of("any", List.of(compare("total", "GT", 5000),
                compare("lines", "GE", 20))), "Orders over 5000 need a contract.")));
        assertThat(json(ok(call(app, "POST", RULES + "/" + id + "/try", admin,
                Map.of("facts", Map.of("total", 100, "lines", 25))))).get("matches").asBoolean()).isTrue();
        assertThat(json(ok(call(app, "POST", RULES + "/" + id + "/try", admin,
                Map.of("facts", Map.of("total", 100, "lines", 2))))).get("matches").asBoolean()).isFalse();

        assertThat(json(ok(call(app, "POST", RULES + "/" + id + "/activate", admin, null))).get("active").asBoolean())
                .isTrue();
        assertProblem(call(app, "PUT", RULES + "/" + id, admin, update(10, null, "Changed")), 409, "CONFLICT");
        assertProblem(call(app, "DELETE", RULES + "/" + id, admin, null), 409, "CONFLICT");

        // Two active rules at a point never share a priority.
        String other = id(created(RULES, rule("other", SUBMIT, 10, null, "REFUSE", null)));
        assertProblem(call(app, "POST", RULES + "/" + other + "/activate", admin, null), 409, "CONFLICT");
        ok(call(app, "PUT", RULES + "/" + other, admin, update(20, null, "Never")));
        ok(call(app, "POST", RULES + "/" + other + "/activate", admin, null));
        assertThat(json(ok(get(app, RULES + "?point=" + SUBMIT + "&active=true", admin)))
                .get("totalItems").asLong()).isEqualTo(2);

        ok(call(app, "POST", RULES + "/" + id + "/deactivate", admin, null));
        ok(call(app, "DELETE", RULES + "/" + id, admin, null), 204);
        assertThat(get(app, RULES + "/" + id, admin).statusCode()).isEqualTo(404);
        assertThat(jdbc.sql("select event from rules_rule_history where rule_id = :id order by created_at, id")
                .param("id", UUID.fromString(id)).query(String.class).list())
                .containsExactly("CREATED", "CHANGED", "ACTIVATED", "DEACTIVATED", "DELETED");
        assertThatThrownBy(() -> jdbc.sql("delete from rules_rule_history").update())
                .hasMessageContaining("Rule history cannot be changed or deleted");
        JsonNode history = json(ok(get(app, RULES + "/" + other + "/history", admin)));
        assertThat(history.get(0).get("actor").asString()).isEqualTo("admin");
        assertThat(history.get(1).get("rule").get("priority").asInt()).isEqualTo(20);
    }

    @Test
    void ordersAreRefusedOrNeedARoleWhenARuleSaysSo() throws Exception {
        String refuse = id(created(RULES, rule("big-orders", SUBMIT, 10, compare("total", "GT", 5000), "REFUSE",
                null, "Orders over 5000 need a framework contract.")));
        String ask = id(created(RULES, rule("finance-signs", APPROVE, 10, compare("total", "GE", 1000),
                "REQUIRE_ROLE", "finance", "Finance approves orders of 1000 or more.")));
        ok(call(app, "POST", RULES + "/" + refuse + "/activate", admin, null));
        ok(call(app, "POST", RULES + "/" + ask + "/activate", admin, null));

        // 200 x 40 = 8000: refused at submit with the rule's message; the order stays a draft.
        String big = order("200");
        HttpResponse<String> refused = call(app, "POST", ORDERS + big + "/submit", admin, null);
        assertProblem(refused, 422, "UNPROCESSABLE_CONTENT");
        assertThat(json(refused).get("detail").asString()).isEqualTo("Orders over 5000 need a framework contract.");
        assertThat(json(ok(get(app, ORDERS + big, admin))).get("status").asString()).isEqualTo("DRAFT");

        // 50 x 40 = 2000: submitted; only someone with the finance role may approve it.
        String middle = order("50");
        ok(call(app, "POST", ORDERS + middle + "/submit", admin, null));
        HttpResponse<String> noRole = call(app, "POST", ORDERS + middle + "/approve", approver, Map.of());
        assertProblem(noRole, 403, "FORBIDDEN");
        assertThat(json(noRole).get("detail").asString()).contains("Finance approves orders of 1000 or more.");
        // Rejecting is never held back by a rule.
        String small = order("10");
        ok(call(app, "POST", ORDERS + small + "/submit", admin, null));
        ok(call(app, "POST", ORDERS + small + "/approve", approver, Map.of()));
        assertThat(json(ok(call(app, "POST", ORDERS + middle + "/approve", finance, Map.of()))).get("status")
                .asString()).isEqualTo("APPROVED");

        // Through a flow, the same rule holds back the approver's task, which stays open.
        String flow = json(ok(call(app, "POST", "/api/v1/workflow/definitions", admin, Map.of("key", "orders", "name",
                "Orders", "subjectType", "procurement.purchase-order", "steps", List.of(Map.of("key", "one", "name",
                        "One", "approval", "ANY", "assignees", List.of(Map.of("type", "USER", "value",
                                "approver")))))), 201)).get("id").asString();
        ok(call(app, "POST", "/api/v1/workflow/definitions/" + flow + "/draft/publish", admin, Map.of("revision", 1)));
        String flowed = order("50");
        ok(call(app, "POST", ORDERS + flowed + "/submit", admin, null));
        String task = json(ok(get(app, "/api/v1/workflow/tasks", approver))).get("items").get(0).get("id").asString();
        assertProblem(call(app, "POST", "/api/v1/workflow/tasks/" + task + "/decision", approver,
                Map.of("decision", "APPROVE")), 403, "FORBIDDEN");
        assertThat(jdbc.sql("select status from workflow_tasks").query(String.class).single()).isEqualTo("OPEN");
        ok(call(app, "POST", "/api/v1/workflow/tasks/" + task + "/decision", approver,
                Map.of("decision", "REJECT", "comment", "Not now")));
        assertThat(json(ok(get(app, ORDERS + flowed, admin))).get("status").asString()).isEqualTo("REJECTED");

        // Switched off, or with the rules module inactive, the rules do nothing.
        ok(call(app, "POST", RULES + "/" + refuse + "/deactivate", admin, null));
        ok(call(app, "POST", ORDERS + big + "/submit", admin, null));
        ok(call(app, "POST", "/api/v1/platform/modules/medusa-rules/deactivate", admin, null));
        try {
            assertThat(app.getBean(BusinessRules.class).check(orgId(), APPROVE, Map.of("total", 2000)))
                    .isEqualTo(RuleOutcome.NONE);
            String next = order("500");
            ok(call(app, "POST", ORDERS + next + "/submit", admin, null));
        } finally {
            ok(call(app, "POST", "/api/v1/platform/modules/medusa-rules/activate", admin, null));
        }
    }

    /** The engine itself: priority order, facts the point does not declare, and points nobody offers. */
    @Test
    void theEngineOnlyCompares() throws Exception {
        String second = id(created(RULES, rule("second", APPROVE, 20, null, "REQUIRE_ROLE", "finance", "Second.")));
        String first = id(created(RULES, rule("first", APPROVE, 5, compare("currency", "IN", List.of("USD", "EUR")),
                "REFUSE", null, "First.")));
        ok(call(app, "POST", RULES + "/" + second + "/activate", admin, null));
        ok(call(app, "POST", RULES + "/" + first + "/activate", admin, null));
        BusinessRules rules = app.getBean(BusinessRules.class);
        RuleOutcome outcome = rules.check(orgId(), APPROVE, Map.of("total", 10, "currency", "EUR"));
        assertThat(outcome.matches()).extracting(match -> match.ruleKey()).containsExactly("first", "second");
        assertThat(outcome.refusal().orElseThrow().message()).isEqualTo("First.");
        assertThat(outcome.requiredRoles()).containsExactly("finance");
        assertThat(rules.check(orgId(), APPROVE, Map.of("currency", "GBP")).matches())
                .extracting(match -> match.action()).containsExactly(RuleActionType.REQUIRE_ROLE);
        assertThat(rules.check(UUID.randomUUID(), APPROVE, Map.of("currency", "EUR"))).isEqualTo(RuleOutcome.NONE);
        assertThatThrownBy(() -> rules.check(orgId(), APPROVE, Map.of("weight", 3)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rules.check(orgId(), APPROVE, Map.of("total", "much")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rules.check(orgId(), "nobody.offers", Map.of()))
                .isInstanceOf(IllegalArgumentException.class);
        // A rule whose point's module is switched off is still listed, but not checked.
        ok(call(app, "POST", "/api/v1/platform/modules/medusa-procurement/deactivate", admin, null));
        try {
            assertThat(rules.check(orgId(), APPROVE, Map.of("currency", "EUR"))).isEqualTo(RuleOutcome.NONE);
            assertThat(json(ok(get(app, RULES + "/" + first, admin))).get("pointAvailable").asBoolean()).isFalse();
        } finally {
            ok(call(app, "POST", "/api/v1/platform/modules/medusa-procurement/activate", admin, null));
        }
    }

    private static UUID orgId() {
        return jdbc.sql("select o.organization_id from users u join user_organizations o on o.user_id = u.id where u.username = 'admin'").query(UUID.class).single();
    }

    /** A draft order of hammers at 40 each. */
    private String order(String quantity) throws Exception {
        return id(ok(call(app, "POST", "/api/v1/procurement/purchase-orders", admin, Map.of("supplierId", acme,
                "warehouseId", main, "lines", List.of(Map.of("productId", hammer, "unitId", pcs, "quantity", quantity,
                        "unitPrice", "40")))), 201));
    }

    private static Map<String, Object> rule(String key, String point, int priority, Map<String, Object> condition,
            String action, String role) {
        return rule(key, point, priority, condition, action, role, "Refused by " + key + ".");
    }

    private static Map<String, Object> rule(String key, String point, int priority, Map<String, Object> condition,
            String action, String role, String message) {
        Map<String, Object> rule = new HashMap<>(Map.of("key", key, "name", "Rule " + key, "point", point,
                "priority", priority, "action", action, "message", message));
        if (condition != null) {
            rule.put("condition", condition);
        }
        if (role != null) {
            rule.put("role", role);
        }
        return rule;
    }

    private static Map<String, Object> update(int priority, Map<String, Object> condition, String message) {
        Map<String, Object> update = new HashMap<>(Map.of("name", "Changed", "priority", priority, "action", "REFUSE",
                "message", message));
        if (condition != null) {
            update.put("condition", condition);
        }
        return update;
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
