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

import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.workflow.api.ApprovalInstance;
import com.medusa.modules.workflow.api.ApprovalRequest;
import com.medusa.modules.workflow.api.ApprovalStatus;
import com.medusa.modules.workflow.api.WorkflowApprovals;
import com.medusa.testmodules.TestModules;
import java.math.BigDecimal;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;

/** Approval flows: drafts, published versions that never change, and approvals started on them (V2 Phase 10, Step 1). */
@Testcontainers(disabledWithoutDocker = true)
class WorkflowDefinitionIT {

    private static final String FLOWS = "/api/v1/workflow/definitions";
    private static final String SUBJECT = TestModules.ApprovableRecords.SUBJECT;

    @Container
    static final PostgreSQLContainer POSTGRES = TestInstance.postgres();

    private static ConfigurableApplicationContext app;
    private static JdbcClient jdbc;
    private static String admin;
    private static AuthenticatedUser caller;
    private static WorkflowApprovals approvals;
    private static TransactionTemplate transaction;

    record Caller(UUID id, String username, UUID organizationId) implements AuthenticatedUser {
    }

    @BeforeAll
    static void start() throws Exception {
        app = TestInstance.startDevelopment(POSTGRES, "acme", TestModules.ApprovableRecords.class);
        jdbc = app.getBean(JdbcClient.class);
        admin = token(app);
        for (String module : List.of("medusa-sample", "medusa-workflow")) {
            ok(call(app, "POST", "/api/v1/platform/modules/" + module + "/activate", admin, null));
        }
        createRole(app, "approver", "workflow.read");
        caller = jdbc.sql("select u.id, u.username, o.organization_id from users u join user_organizations o on o.user_id = u.id where u.username = 'admin'")
                .query(Caller.class).single();
        approvals = app.getBean(WorkflowApprovals.class);
        transaction = app.getBean(TransactionTemplate.class);
    }

    @AfterAll
    static void stop() {
        if (app != null) {
            app.close();
        }
    }

    @BeforeEach
    void clean() {
        jdbc.sql("truncate workflow_history, workflow_tasks, workflow_instances, workflow_definition_versions, workflow_definitions").update();
    }

    @Test
    void draftsChangeAndPublishedVersionsNever() throws Exception {
        JsonNode subjects = json(ok(get(app, "/api/v1/workflow/subjects", admin)));
        assertThat(subjects.valueStream().map(subject -> subject.get("key").asString())).contains(SUBJECT);

        JsonNode flow = json(created(FLOWS, Map.of("key", "record-approval", "name", " Record approval ",
                "subjectType", SUBJECT, "steps", List.of(step("manager", "ANY", role("approver"),
                        compare("amount", "GT", "1000"))))));
        String id = flow.get("id").asString();
        assertThat(flow.get("name").asString()).isEqualTo("Record approval");
        assertThat(flow.get("subjectName").asString()).isEqualTo("Sample records");
        assertThat(versions(flow)).containsExactly("1 DRAFT");

        JsonNode draft = json(ok(get(app, FLOWS + "/" + id + "/versions/1", admin)));
        assertThat(draft.get("revision").asInt()).isEqualTo(1);
        JsonNode condition = draft.get("steps").get(0).get("condition");
        assertThat(condition.get("value").decimalValue()).isEqualByComparingTo("1000");
        assertThat(condition.has("all")).isFalse();

        JsonNode saved = json(ok(call(app, "PUT", FLOWS + "/" + id + "/draft", admin, Map.of("steps", List.of(
                step("manager", "ANY", role("approver"), compare("amount", "GT", 1000)),
                step("director", "ALL", person("admin"), Map.of("any", List.of(compare("amount", "GE", "50000"),
                        compare("urgent", "EQ", true)))))))));
        assertThat(saved.get("number").asInt()).isEqualTo(1);
        assertThat(saved.get("revision").asInt()).isEqualTo(2);

        // The publisher saw revision 1; it changed since.
        assertProblem(call(app, "POST", FLOWS + "/" + id + "/draft/publish", admin, Map.of("revision", 1)), 409,
                "CONFLICT");
        JsonNode published = json(ok(call(app, "POST", FLOWS + "/" + id + "/draft/publish", admin,
                Map.of("revision", 2))));
        assertThat(versions(published)).containsExactly("1 PUBLISHED");
        assertThat(json(ok(get(app, FLOWS + "?subjectType=" + SUBJECT, admin))).get("items")).singleElement()
                .satisfies(item -> {
                    assertThat(item.get("publishedVersion").asInt()).isEqualTo(1);
                    assertThat(item.get("draftVersion").isNull()).isTrue();
                });

        // Nothing changes a published version, not even the database's owner.
        assertThatThrownBy(() -> jdbc.sql("update workflow_definition_versions set steps = '[]'").update())
                .hasMessageContaining("A published workflow version cannot be changed or deleted");
        assertThatThrownBy(() -> jdbc.sql("delete from workflow_definition_versions").update())
                .hasMessageContaining("A published workflow version cannot be changed or deleted");

        UUID record = UUID.randomUUID();
        ApprovalInstance first = start(record, Map.of("amount", new BigDecimal("1200.50"), "urgent", false,
                "neededBy", LocalDate.of(2027, 1, 15)));
        assertThat(first.version()).isEqualTo(1);
        assertThat(first.round()).isEqualTo(1);
        assertThat(first.status()).isEqualTo(ApprovalStatus.RUNNING);
        assertThat(first.definitionKey()).isEqualTo("record-approval");
        assertThat(start(record, Map.of("amount", 5)).id()).isEqualTo(first.id());
        assertThat(jdbc.sql("select facts->>'neededBy' from workflow_instances").query(String.class).single())
                .isEqualTo("2027-01-15");

        // Version 2: the running approval stays on version 1.
        JsonNode second = json(ok(call(app, "PUT", FLOWS + "/" + id + "/draft", admin, Map.of("steps", List.of(
                step("manager", "ANY", role("approver"), null))))));
        assertThat(second.get("number").asInt()).isEqualTo(2);
        JsonNode republished = json(ok(call(app, "POST", FLOWS + "/" + id + "/draft/publish", admin,
                Map.of("revision", second.get("revision").asInt()))));
        assertThat(versions(republished)).containsExactly("2 PUBLISHED", "1 RETIRED");
        assertThat(json(ok(get(app, FLOWS + "/" + id + "/versions/1", admin))).get("steps")).hasSize(2);
        assertThat(approvals.latest(caller.organizationId(), SUBJECT, record).orElseThrow().version()).isEqualTo(1);

        // Rejected, then asked again: the next round, on version 2.
        jdbc.sql("update workflow_instances set status = 'REJECTED', finished_at = now(), current_step = null").update();
        ApprovalInstance again = start(record, Map.of("amount", "900"));
        assertThat(again.round()).isEqualTo(2);
        assertThat(again.version()).isEqualTo(2);
        assertThat(again.id()).isNotEqualTo(first.id());

        // A draft can be thrown away; the published flow stays and cannot be deleted.
        ok(call(app, "PUT", FLOWS + "/" + id + "/draft", admin, Map.of("steps", List.of())));
        assertThat(versions(json(ok(call(app, "DELETE", FLOWS + "/" + id + "/draft", admin, null)))))
                .containsExactly("2 PUBLISHED", "1 RETIRED");
        assertProblem(call(app, "DELETE", FLOWS + "/" + id, admin, null), 409, "CONFLICT");
        assertThat(jdbc.sql("select action from audit_events where target = :target order by created_at")
                .param("target", "workflow-definition:" + id).query(String.class).list()).containsExactly("workflow.definition.created",
                "workflow.definition.published", "workflow.definition.published");
    }

    @Test
    void flowsThatDoNotFitAreRefused() throws Exception {
        assertProblem(call(app, "POST", FLOWS, admin, Map.of("key", "Bad Key", "name", "X", "subjectType", SUBJECT)),
                400, "VALIDATION_FAILED");
        assertProblem(call(app, "POST", FLOWS, admin, Map.of("key", "x", "name", "X", "subjectType", "nothing.here")),
                422, "UNPROCESSABLE_CONTENT");
        assertRefused(step("a", "ANY", role("no-such-role"), null), "there is no role 'no-such-role'");
        assertRefused(step("a", "ANY", person("nobody"), null), "there is no active user 'nobody'");
        assertRefused(step("a", "ANY", role("approver"), compare("colour", "EQ", "red")), "has no fact 'colour'");
        assertRefused(step("a", "ANY", role("approver"), compare("category", "GT", "b")), "cannot be compared with GT");
        assertRefused(step("a", "ANY", role("approver"), compare("amount", "GT", "lots")), "not a number");
        assertRefused(step("a", "ANY", role("approver"), compare("neededBy", "LT", "15/01/2027")), "not a date");
        assertRefused(step("a", "ANY", role("approver"), compare("category", "IN", List.of())), "IN needs a list");
        Map<String, Object> both = new HashMap<>(compare("amount", "GT", 1));
        both.put("all", List.of(compare("urgent", "EQ", true)));
        assertRefused(step("a", "ANY", role("approver"), both), "either a list under 'all' or 'any'");
        Map<String, Object> deep = compare("amount", "GT", 1);
        for (int i = 0; i < 3; i++) {
            deep = Map.of("all", List.of(deep));
        }
        assertRefused(step("a", "ANY", role("approver"), deep), "nested at most 3 deep");

        JsonNode twice = json(call(app, "POST", FLOWS, admin, Map.of("key", "x", "name", "X", "subjectType", SUBJECT,
                "steps", List.of(step("a", "ANY", role("approver"), null), step("a", "ANY", role("approver"), null)))));
        assertThat(twice.get("detail").asString()).contains("Step 2: the key 'a' is used by an earlier step.");

        // An empty draft can be saved but not published, and a flow never published can be deleted.
        String id = json(created(FLOWS, Map.of("key", "x", "name", "X", "subjectType", SUBJECT))).get("id").asString();
        assertProblem(call(app, "POST", FLOWS, admin, Map.of("key", "x", "name", "Y", "subjectType", SUBJECT)), 409,
                "CONFLICT");
        assertProblem(call(app, "POST", FLOWS, admin, Map.of("key", "y", "name", "Y", "subjectType", SUBJECT)), 409,
                "CONFLICT");
        HttpResponse<String> empty = call(app, "POST", FLOWS + "/" + id + "/draft/publish", admin, Map.of("revision", 1));
        assertProblem(empty, 422, "UNPROCESSABLE_CONTENT");
        assertThat(json(empty).get("detail").asString()).contains("at least one step");
        assertProblem(call(app, "DELETE", FLOWS + "/" + id + "/draft", admin, null), 422, "UNPROCESSABLE_CONTENT");
        assertThat(call(app, "DELETE", FLOWS + "/" + id, admin, null).statusCode()).isEqualTo(204);
        assertThat(jdbc.sql("select count(*) from workflow_definition_versions").query(Long.class).single()).isZero();

        // Approvals ask only with facts the kind of record has, and only when a flow is published.
        assertThatThrownBy(() -> start(UUID.randomUUID(), Map.of("amount", 1)))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> start(UUID.randomUUID(), Map.of("colour", "red")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> start(UUID.randomUUID(), Map.of("amount", "lots")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /** Six publishers and six starters at once: one published version, one running approval. */
    @Test
    void manyAtOnceWinOnce() throws Exception {
        String id = publishable();
        List<Integer> statuses = atOnce(6, () -> call(app, "POST", FLOWS + "/" + id + "/draft/publish", admin,
                Map.of("revision", 1)).statusCode());
        assertThat(statuses).containsOnlyOnce(200).containsOnly(200, 422);
        assertThat(jdbc.sql("select count(*) from workflow_definition_versions where status = 'PUBLISHED'")
                .query(Long.class).single()).isOne();

        UUID record = UUID.randomUUID();
        List<UUID> started = atOnce(6, () -> start(record, Map.of("amount", 10)).id());
        assertThat(started).containsOnly(started.getFirst());
        assertThat(jdbc.sql("select count(*) from workflow_instances").query(Long.class).single()).isOne();
    }

    @Test
    void otherOrganizationsPermissionsAndInactiveModulesAreEnforced() throws Exception {
        String id = publishable();
        String stranger = user(otherOrganization(), "workflow.read", "workflow.manage");
        assertProblem(get(app, FLOWS + "/" + id, stranger), 404, "NOT_FOUND");
        assertProblem(call(app, "PUT", FLOWS + "/" + id + "/draft", stranger, Map.of("steps", List.of())), 404,
                "NOT_FOUND");
        assertThat(json(ok(get(app, FLOWS, stranger))).get("totalItems").asLong()).isZero();

        String reader = user(null, "workflow.read");
        ok(get(app, FLOWS + "/" + id, reader));
        assertThat(call(app, "POST", FLOWS + "/" + id + "/draft/publish", reader, Map.of("revision", 1)).statusCode())
                .isEqualTo(403);
        assertThat(call(app, "PUT", FLOWS + "/" + id, reader, Map.of("name", "Mine")).statusCode()).isEqualTo(403);
        assertThat(get(app, FLOWS, user(null)).statusCode()).isEqualTo(403);

        ok(call(app, "POST", FLOWS + "/" + id + "/draft/publish", admin, Map.of("revision", 1)));
        assertThat(approvals.hasPublishedFlow(caller.organizationId(), SUBJECT)).isTrue();

        // Without its module, a kind of record is not offered, and approvals fall back to the module's own rule.
        ok(call(app, "POST", "/api/v1/platform/modules/medusa-sample/deactivate", admin, null));
        try {
            assertThat(approvals.hasPublishedFlow(caller.organizationId(), SUBJECT)).isFalse();
            assertThat(json(ok(get(app, "/api/v1/workflow/subjects", admin))).valueStream()
                    .map(subject -> subject.get("key").asString())).doesNotContain(SUBJECT);
            assertThat(json(ok(get(app, FLOWS + "/" + id, admin))).get("subjectAvailable").asBoolean()).isFalse();
            assertProblem(call(app, "PUT", FLOWS + "/" + id + "/draft", admin, Map.of("steps", List.of())), 422,
                    "UNPROCESSABLE_CONTENT");
        } finally {
            ok(call(app, "POST", "/api/v1/platform/modules/medusa-sample/activate", admin, null));
        }

        ok(call(app, "POST", "/api/v1/platform/modules/medusa-workflow/deactivate", admin, null));
        try {
            assertProblem(get(app, FLOWS, admin), 403, "MODULE_INACTIVE");
            assertThat(approvals.hasPublishedFlow(caller.organizationId(), SUBJECT)).isFalse();
        } finally {
            ok(call(app, "POST", "/api/v1/platform/modules/medusa-workflow/activate", admin, null));
        }
    }

    private static String publishable() throws Exception {
        return json(created(FLOWS, Map.of("key", "record-approval", "name", "Record approval", "subjectType", SUBJECT,
                "steps", List.of(step("manager", "ANY", role("approver"), null))))).get("id").asString();
    }

    private static void assertRefused(Map<String, Object> step, String problem) throws Exception {
        HttpResponse<String> response = call(app, "POST", FLOWS, admin, Map.of("key", "x", "name", "X",
                "subjectType", SUBJECT, "steps", List.of(step)));
        assertProblem(response, 422, "UNPROCESSABLE_CONTENT");
        assertThat(json(response).get("detail").asString()).contains(problem);
    }

    private static ApprovalInstance start(UUID record, Map<String, Object> facts) {
        return transaction.execute(status -> approvals.start(caller,
                new ApprovalRequest(SUBJECT, record, "REC-1", facts)));
    }

    private static Map<String, Object> step(String key, String approval, Map<String, Object> assignee,
            Map<String, Object> condition) {
        Map<String, Object> step = new HashMap<>(Map.of("key", key, "name", "Step " + key, "approval", approval,
                "assignees", List.of(assignee)));
        if (condition != null) {
            step.put("condition", condition);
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

    private static List<String> versions(JsonNode flow) {
        return flow.get("versions").valueStream()
                .map(version -> version.get("number").asInt() + " " + version.get("status").asString()).toList();
    }

    private static <T> List<T> atOnce(int times, Callable<T> work) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(times);
        try {
            CountDownLatch ready = new CountDownLatch(times);
            List<Future<T>> futures = new ArrayList<>();
            for (int i = 0; i < times; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    ready.await();
                    return work.call();
                }));
            }
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get());
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    private static UUID otherOrganization() {
        UUID id = UUID.randomUUID();
        jdbc.sql("insert into organizations values (:id, :code, 'Other', true, now(), now())")
                .param("id", id).param("code", "other-" + id.toString().substring(0, 8)).update();
        return id;
    }

    private static String user(UUID organizationId, String... permissions) throws Exception {
        String name = "user-" + UUID.randomUUID().toString().substring(0, 8);
        String id = json(ok(call(app, "POST", "/api/v1/platform/users", admin,
                Map.of("username", name, "email", name + "@example.com", "password", PASSWORD)), 201))
                .get("id").asString();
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
}
