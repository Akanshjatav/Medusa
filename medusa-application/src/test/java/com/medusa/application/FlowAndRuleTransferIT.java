package com.medusa.application;

import static com.medusa.application.TestApi.PASSWORD;
import static com.medusa.application.TestApi.call;
import static com.medusa.application.TestApi.get;
import static com.medusa.application.TestApi.json;
import static com.medusa.application.TestApi.request;
import static com.medusa.application.TestApi.send;
import static com.medusa.application.TestApi.token;
import static com.medusa.application.TestInstance.createRole;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;

/** Published flows and business rules move with the configuration package (V2 Phase 10, Step 6). */
@Testcontainers(disabledWithoutDocker = true)
class FlowAndRuleTransferIT {

    private static final String TRANSFER = "/api/v1/platform/configuration-transfer";
    private static final String FLOWS = "/api/v1/workflow/definitions";
    private static final String RULES = "/api/v1/rules";
    private static final String SUBMIT = "procurement.purchase-order.submit";
    private static final String APPROVE = "procurement.purchase-order.approve";

    @Container
    static final PostgreSQLContainer SOURCE_DB = TestInstance.postgres();
    @Container
    static final PostgreSQLContainer TARGET_DB = TestInstance.postgres();

    private static ConfigurableApplicationContext source;
    private static ConfigurableApplicationContext target;
    private static String sourceAdmin;
    private static String targetAdmin;

    @BeforeAll
    static void start() throws Exception {
        source = TestInstance.startDevelopment(SOURCE_DB, "acme-dev");
        target = TestInstance.startDevelopment(TARGET_DB, "acme-test");
        sourceAdmin = token(source);
        targetAdmin = token(target);
        for (var app : List.of(source, target)) {
            for (String module : List.of("medusa-warehouse", "medusa-inventory", "medusa-supplier",
                    "medusa-procurement", "medusa-workflow", "medusa-rules")) {
                ok(call(app, "POST", "/api/v1/platform/modules/" + module + "/activate", token(app), null), 200);
            }
            createRole(app, "po-approver", "procurement.order.approve");
            createRole(app, "finance", "procurement.order.read");
        }
        user(source, sourceAdmin, "director");
    }

    @AfterAll
    static void stop() {
        for (var app : new ConfigurableApplicationContext[] {source, target}) {
            if (app != null) {
                app.close();
            }
        }
    }

    @Test
    void flowsAndRulesMoveAndChangeAsAWhole() throws Exception {
        // In the source: a published flow naming a role and a person, a draft-only flow, and three rules.
        String flow = id(ok(call(source, "POST", FLOWS, sourceAdmin, Map.of("key", "orders", "name", "Orders",
                "subjectType", "procurement.purchase-order", "steps", List.of(
                        step("manager", Map.of("type", "ROLE", "value", "po-approver"), null),
                        step("director", Map.of("type", "USER", "value", "director"),
                                Map.of("fact", "total", "operator", "GE", "value", 10000))))), 201));
        ok(call(source, "POST", FLOWS + "/" + flow + "/draft/publish", sourceAdmin, Map.of("revision", 1)), 200);
        String big = rule(source, sourceAdmin, "big-orders", SUBMIT, 10, Map.of("fact", "total", "operator", "GT",
                "value", 50000), "REFUSE", null, true);
        String finance = rule(source, sourceAdmin, "finance-signs", APPROVE, 10, Map.of("fact", "total",
                "operator", "GE", "value", 1000), "REQUIRE_ROLE", "finance", true);
        rule(source, sourceAdmin, "later", APPROVE, 20, null, "REFUSE", null, false);

        String file = export();
        assertThat(file).contains("\"workflow.flow\"", "\"rules.rule\"", "director").doesNotContain(flow, big);

        // The target has no user called director: the flow is blocked and nothing is imported.
        JsonNode blocked = ok(post(target, "/import", targetAdmin, file), 422);
        assertThat(blocked.get("applied").asBoolean()).isFalse();
        assertThat(actions(blocked)).contains("workflow.flow Flow · Orders BLOCKED", "rules.rule Rule · Rule big-orders CREATE",
                "rules.rule Rule · Rule finance-signs CREATE", "rules.rule Rule · Rule later CREATE");
        assertThat(count(target, "rules_rules")).isZero();

        user(target, targetAdmin, "director");
        JsonNode imported = ok(post(target, "/import", targetAdmin, file), 200);
        assertThat(imported.get("applied").asBoolean()).as(imported.toString()).isTrue();
        JsonNode flows = ok(get(target, FLOWS, targetAdmin), 200).get("items");
        assertThat(flows.get(0).get("key").asString()).isEqualTo("orders");
        assertThat(flows.get(0).get("publishedVersion").asInt()).isEqualTo(1);
        assertThat(target.getBean(JdbcClient.class).sql("select key || ':' || active from rules_rules order by key")
                .query(String.class).list()).containsExactly("big-orders:true", "finance-signs:true", "later:false");

        // Imported again: nothing changes.
        assertThat(actions(ok(post(target, "/preview", targetAdmin, file), 200)))
                .allMatch(action -> action.endsWith("UNCHANGED"));

        // In the source: the two approve rules swap priorities and the flow gets a third step.
        ok(call(source, "POST", RULES + "/" + finance + "/deactivate", sourceAdmin, null), 200);
        ok(call(source, "PUT", RULES + "/" + finance, sourceAdmin, Map.of("name", "Rule finance-signs",
                "priority", 30, "action", "REQUIRE_ROLE", "role", "finance", "message", "Finance signs.",
                "condition", Map.of("fact", "total", "operator", "GE", "value", 1000))), 200);
        String later = json(get(source, RULES + "?point=" + APPROVE, sourceAdmin)).get("items").valueStream()
                .filter(item -> item.get("key").asString().equals("later")).findFirst().orElseThrow().get("id")
                .asString();
        ok(call(source, "PUT", RULES + "/" + later, sourceAdmin, Map.of("name", "Rule later", "priority", 10,
                "action", "REFUSE", "message", "Not yet.")), 200);
        ok(call(source, "POST", RULES + "/" + later + "/activate", sourceAdmin, null), 200);
        ok(call(source, "POST", RULES + "/" + finance + "/activate", sourceAdmin, null), 200);
        int revision = ok(call(source, "PUT", FLOWS + "/" + flow + "/draft", sourceAdmin, Map.of("steps", List.of(
                step("manager", Map.of("type", "ROLE", "value", "po-approver"), null),
                step("director", Map.of("type", "USER", "value", "director"), Map.of("fact", "total",
                        "operator", "GE", "value", 10000)),
                step("finance", Map.of("type", "ROLE", "value", "finance"), null)))), 200).get("revision").asInt();
        ok(call(source, "POST", FLOWS + "/" + flow + "/draft/publish", sourceAdmin, Map.of("revision", revision)), 200);
        String changed = export();

        // A draft in the target blocks the flow, and so the whole package.
        String targetFlow = flows.get(0).get("id").asString();
        ok(call(target, "PUT", FLOWS + "/" + targetFlow + "/draft", targetAdmin, Map.of("steps", List.of(
                step("manager", Map.of("type", "ROLE", "value", "po-approver"), null)))), 200);
        assertThat(actions(ok(post(target, "/preview", targetAdmin, changed), 200)))
                .contains("workflow.flow Flow · Orders BLOCKED");
        ok(call(target, "DELETE", FLOWS + "/" + targetFlow + "/draft", targetAdmin, null), 200);

        JsonNode updated = ok(post(target, "/import", targetAdmin, changed), 200);
        assertThat(updated.get("applied").asBoolean()).as(updated.toString()).isTrue();
        assertThat(actions(updated)).containsExactly(
                "rules.rule Rule · Rule later UPDATE",
                "rules.rule Rule · Rule finance-signs UPDATE",
                "rules.rule Rule · Rule big-orders UNCHANGED",
                "workflow.flow Flow · Orders UPDATE");
        assertThat(ok(get(target, FLOWS + "/" + targetFlow, targetAdmin), 200).get("versions").get(0).get("number")
                .asInt()).isEqualTo(2);
        assertThat(target.getBean(JdbcClient.class)
                .sql("select key || ':' || priority || ':' || active from rules_rules where point = :point order by key")
                .param("point", APPROVE).query(String.class).list())
                .containsExactly("finance-signs:30:true", "later:10:true");

        // With the rules module switched off here, its items are blocked.
        ok(call(target, "POST", "/api/v1/platform/modules/medusa-rules/deactivate", targetAdmin, null), 200);
        try {
            assertThat(actions(ok(post(target, "/preview", targetAdmin, changed), 200)))
                    .contains("MODULE_ITEM rules.rule BLOCKED");
        } finally {
            ok(call(target, "POST", "/api/v1/platform/modules/medusa-rules/activate", targetAdmin, null), 200);
        }
    }

    private static String export() throws Exception {
        HttpResponse<String> export = get(source, TRANSFER + "/export", sourceAdmin);
        assertThat(export.statusCode()).as(export.body()).isEqualTo(200);
        return export.body();
    }

    private static Map<String, Object> step(String key, Map<String, Object> assignee, Map<String, Object> condition) {
        Map<String, Object> step = new HashMap<>(Map.of("key", key, "name", "Step " + key, "approval", "ANY",
                "assignees", List.of(assignee)));
        if (condition != null) {
            step.put("condition", condition);
        }
        return step;
    }

    private static String rule(ConfigurableApplicationContext app, String token, String key, String point,
            int priority, Map<String, Object> condition, String action, String role, boolean active) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("key", key, "name", "Rule " + key, "point", point,
                "priority", priority, "action", action, "message", "Message of " + key + "."));
        if (condition != null) {
            body.put("condition", condition);
        }
        if (role != null) {
            body.put("role", role);
        }
        String id = id(ok(call(app, "POST", RULES, token, body), 201));
        if (active) {
            ok(call(app, "POST", RULES + "/" + id + "/activate", token, null), 200);
        }
        return id;
    }

    private static void user(ConfigurableApplicationContext app, String token, String name) throws Exception {
        ok(call(app, "POST", "/api/v1/platform/users", token,
                Map.of("username", name, "email", name + "@example.com", "password", PASSWORD)), 201);
    }

    private static long count(ConfigurableApplicationContext app, String table) {
        return app.getBean(JdbcClient.class).sql("select count(*) from " + table).query(Long.class).single();
    }

    private static HttpResponse<String> post(ConfigurableApplicationContext app, String path, String token,
            String file) throws Exception {
        return send(request(app, TRANSFER + path)
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(file)));
    }

    private static List<String> actions(JsonNode plan) {
        return plan.get("items").valueStream().map(item -> item.get("kind").asString() + " "
                + item.get("name").asString() + " " + item.get("action").asString()).toList();
    }

    private static String id(JsonNode body) {
        return body.get("id").asString();
    }

    private static JsonNode ok(HttpResponse<String> response, int status) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        return json(response);
    }
}
