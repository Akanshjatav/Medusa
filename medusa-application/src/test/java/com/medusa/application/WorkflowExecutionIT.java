package com.medusa.application;

import static com.medusa.application.TestApi.PASSWORD;
import static com.medusa.application.TestApi.assertProblem;
import static com.medusa.application.TestApi.call;
import static com.medusa.application.TestApi.get;
import static com.medusa.application.TestApi.json;
import static com.medusa.application.TestApi.token;
import static com.medusa.application.TestInstance.createRole;
import static org.assertj.core.api.Assertions.assertThat;

import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.workflow.api.ApprovalInstance;
import com.medusa.modules.workflow.api.ApprovalOutcome;
import com.medusa.modules.workflow.api.ApprovalRequest;
import com.medusa.modules.workflow.api.ApprovalStatus;
import com.medusa.modules.workflow.api.WorkflowApprovals;
import com.medusa.testmodules.TestModules;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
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

/** Approvals running through their steps: tasks, decisions, branches and history (V2 Phase 10, Step 2). */
@Testcontainers(disabledWithoutDocker = true)
class WorkflowExecutionIT {

    private static final String FLOWS = "/api/v1/workflow/definitions";
    private static final String TASKS = "/api/v1/workflow/tasks";
    private static final String INSTANCES = "/api/v1/workflow/instances/";
    private static final String SUBJECT = TestModules.ApprovableRecords.SUBJECT;
    private static final List<ApprovalOutcome> OUTCOMES = TestModules.ApprovableRecords.OUTCOMES;

    @Container
    static final PostgreSQLContainer POSTGRES = TestInstance.postgres();

    private static ConfigurableApplicationContext app;
    private static JdbcClient jdbc;
    private static String admin;
    private static WorkflowApprovals approvals;
    private static TransactionTemplate transaction;
    private static String buyerRole;
    private static Person requester;
    private static Person buyer;
    private static Person otherBuyer;
    private static Person boss;
    private static Person outsider;

    record Caller(UUID id, String username, UUID organizationId) implements AuthenticatedUser {
    }

    record Person(Caller caller, String token) {
    }

    @BeforeAll
    static void start() throws Exception {
        app = TestInstance.startDevelopment(POSTGRES, "acme", TestModules.ApprovableRecords.class);
        jdbc = app.getBean(JdbcClient.class);
        admin = token(app);
        for (String module : List.of("medusa-sample", "medusa-workflow")) {
            ok(call(app, "POST", "/api/v1/platform/modules/" + module + "/activate", admin, null));
        }
        approvals = app.getBean(WorkflowApprovals.class);
        transaction = app.getBean(TransactionTemplate.class);
        // Approvers need no workflow permission: a task is theirs because it names them or their role.
        buyerRole = createRole(app, "buyer", "sample.record.read");
        String plain = createRole(app, "clerk", "sample.record.read");
        requester = person(null, plain);
        buyer = person(null, buyerRole);
        otherBuyer = person(null, buyerRole);
        boss = person("boss", plain);
        outsider = person(null, plain);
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
        OUTCOMES.clear();
        TestModules.ApprovableRecords.refuse = false;
        // Every record is checked by a buyer; from 1000 a buyer and the boss both approve; urgent ones go to the boss last.
        publish(List.of(
                step("check", "ANY", List.of(role("buyer")), null),
                step("finance", "ALL", List.of(role("buyer"), person("boss")), compare("amount", "GE", 1000)),
                step("director", "ANY", List.of(person("boss")), compare("urgent", "EQ", true))));
    }

    @AfterEach
    void reset() {
        TestModules.ApprovableRecords.refuse = false;
    }

    @Test
    void stepsRunInOrderAndSkipWhatDoesNotApply() throws Exception {
        UUID small = UUID.randomUUID();
        ApprovalInstance started = start(small, "REC-1", Map.of("amount", 500, "urgent", false));
        assertThat(started.status()).isEqualTo(ApprovalStatus.RUNNING);

        // The buyers see the task; the person who asked and the others do not.
        assertThat(references(buyer)).containsExactly("REC-1");
        assertThat(references(otherBuyer)).containsExactly("REC-1");
        assertThat(references(requester)).isEmpty();
        assertThat(references(boss)).isEmpty();
        String check = taskOf(buyer, "REC-1");
        assertProblem(decide(requester, check, "APPROVE", null), 403, "FORBIDDEN");
        assertProblem(decide(outsider, check, "APPROVE", null), 403, "FORBIDDEN");

        JsonNode approved = json(ok(decide(buyer, check, "APPROVE", "Fine")));
        assertThat(approved.get("status").asString()).isEqualTo("APPROVED");
        assertThat(states(approved)).containsExactly("check APPROVED", "finance SKIPPED", "director SKIPPED");
        assertThat(events(approved)).containsExactly("STARTED", "STEP_STARTED check", "TASK_APPROVED check",
                "STEP_APPROVED check", "STEP_SKIPPED finance", "STEP_SKIPPED director", "APPROVED");
        assertThat(approved.get("history").get(2).get("actor").asString()).isEqualTo(buyer.caller().username());
        assertThat(approved.get("history").get(2).get("comment").asString()).isEqualTo("Fine");
        assertThat(OUTCOMES).singleElement().satisfies(outcome -> {
            assertThat(outcome.subjectId()).isEqualTo(small);
            assertThat(outcome.status()).isEqualTo(ApprovalStatus.APPROVED);
            assertThat(outcome.decidedBy().id()).isEqualTo(buyer.caller().id());
        });

        // Sent again, the same decision changes nothing; another one is refused.
        assertThat(events(json(ok(decide(buyer, check, "APPROVE", "Fine"))))).hasSize(7);
        assertProblem(decide(buyer, check, "REJECT", "No"), 409, "CONFLICT");
        assertThat(OUTCOMES).hasSize(1);
        assertThat(references(otherBuyer)).isEmpty();
        assertThat(json(ok(get(app, TASKS + "?decided=true", buyer.token()))).get("items")).singleElement()
                .satisfies(task -> assertThat(task.get("status").asString()).isEqualTo("APPROVED"));
        assertThat(jdbc.sql("select status from workflow_tasks").query(String.class).list()).containsExactly("APPROVED");

        // A large, urgent record: all three steps; finance needs a buyer and the boss.
        UUID large = UUID.randomUUID();
        start(large, "REC-2", Map.of("amount", "5000", "urgent", true));
        ok(decide(otherBuyer, taskOf(otherBuyer, "REC-2"), "APPROVE", null));
        // The buyer who checked it may still approve finance: it is another step.
        JsonNode half = json(ok(decide(otherBuyer, taskOf(otherBuyer, "REC-2"), "APPROVE", null)));
        assertThat(states(half)).containsExactly("check APPROVED", "finance WAITING", "director NOT_REACHED");
        assertThat(half.get("steps").get(1).get("tasks").valueStream()
                .map(task -> task.get("assigneeValue").asString() + " " + task.get("status").asString()))
                .containsExactly("buyer APPROVED", "boss OPEN");
        assertThat(references(buyer)).isEmpty();
        ok(decide(boss, taskOf(boss, "REC-2"), "APPROVE", null));
        assertThat(OUTCOMES).hasSize(1);
        JsonNode done = json(ok(decide(boss, taskOf(boss, "REC-2"), "APPROVE", "Go ahead")));
        assertThat(states(done)).containsExactly("check APPROVED", "finance APPROVED", "director APPROVED");
        assertThat(done.get("status").asString()).isEqualTo("APPROVED");
        assertThat(OUTCOMES).hasSize(2);
        assertThat(OUTCOMES.get(1).comment()).isEqualTo("Go ahead");

        // No step applies: approved at once, and the module is not called; it acts on what start returns.
        publish(List.of(step("finance", "ANY", List.of(role("buyer")), compare("amount", "GE", 1000))));
        assertThat(start(UUID.randomUUID(), "REC-3", Map.of("amount", 10)).status()).isEqualTo(ApprovalStatus.APPROVED);
        assertThat(OUTCOMES).hasSize(2);
    }

    @Test
    void aRejectionEndsTheApprovalAndAskingAgainStartsTheNextRound() throws Exception {
        UUID record = UUID.randomUUID();
        start(record, "REC-1", Map.of("amount", 2000));
        String check = taskOf(buyer, "REC-1");
        assertProblem(decide(buyer, check, "REJECT", " "), 422, "UNPROCESSABLE_CONTENT");
        JsonNode rejected = json(ok(decide(buyer, check, "REJECT", "Wrong supplier")));
        assertThat(rejected.get("status").asString()).isEqualTo("REJECTED");
        assertThat(states(rejected)).containsExactly("check REJECTED", "finance NOT_REACHED", "director NOT_REACHED");
        assertThat(events(rejected)).endsWith("TASK_REJECTED check", "REJECTED check");
        assertThat(OUTCOMES).singleElement().satisfies(outcome -> {
            assertThat(outcome.status()).isEqualTo(ApprovalStatus.REJECTED);
            assertThat(outcome.comment()).isEqualTo("Wrong supplier");
        });
        assertThat(references(otherBuyer)).isEmpty();

        ApprovalInstance again = start(record, "REC-1", Map.of("amount", 2000));
        assertThat(again.round()).isEqualTo(2);
        assertThat(references(otherBuyer)).containsExactly("REC-1");

        // The module withdraws it: the task closes and can no longer be decided.
        Optional<ApprovalInstance> withdrawn = transaction.execute(
                status -> approvals.cancel(requester.caller(), SUBJECT, record, "Back to draft"));
        assertThat(withdrawn).hasValueSatisfying(cancelled -> assertThat(cancelled.status()).isEqualTo(ApprovalStatus.CANCELLED));
        Optional<ApprovalInstance> nothing = transaction.execute(
                status -> approvals.cancel(requester.caller(), SUBJECT, record, null));
        assertThat(nothing).isEmpty();
        String closed = jdbc.sql("select id from workflow_tasks where status = 'CLOSED'").query(String.class).single();
        assertProblem(decide(otherBuyer, closed, "APPROVE", null), 409, "CONFLICT");
        assertThat(OUTCOMES).hasSize(1);
        assertThat(events(json(ok(get(app, INSTANCES + again.id(), admin))))).endsWith("CANCELLED");
        assertThat(json(ok(get(app, INSTANCES + again.id(), admin))).get("history").get(2).get("comment").asString())
                .isEqualTo("Back to draft");
    }

    @Test
    void onePersonDecidesAStepOnce() throws Exception {
        // The boss gets the buyer role too, but must not approve both finance tasks alone.
        String bossId = boss.caller().id().toString();
        ok(call(app, "PUT", "/api/v1/platform/users/" + bossId + "/roles", admin,
                Map.of("roleIds", List.of(buyerRole))));
        try {
            start(UUID.randomUUID(), "REC-1", Map.of("amount", 2000));
            ok(decide(buyer, taskOf(buyer, "REC-1"), "APPROVE", null));
            List<String> bossTasks = json(ok(get(app, TASKS, boss.token()))).get("items").valueStream()
                    .map(task -> task.get("id").asString()).toList();
            assertThat(bossTasks).hasSize(2);
            ok(decide(boss, bossTasks.get(0), "APPROVE", null));
            assertProblem(decide(boss, bossTasks.get(1), "APPROVE", null), 409, "CONFLICT");
            assertThat(references(boss)).isEmpty();
        } finally {
            ok(call(app, "PUT", "/api/v1/platform/users/" + bossId + "/roles", admin, Map.of("roleIds", List.of())));
        }
    }

    /** The same task approved by two buyers at once, and by one buyer six times at once. */
    @Test
    void decisionsAtOnceCountOnce() throws Exception {
        start(UUID.randomUUID(), "REC-1", Map.of("amount", 10));
        String check = taskOf(buyer, "REC-1");
        List<Integer> statuses = atOnce(8, i -> decide(i % 2 == 0 ? buyer : otherBuyer, check, "APPROVE", null)
                .statusCode());
        assertThat(statuses).containsOnly(200, 409).contains(200);
        assertThat(OUTCOMES).hasSize(1);
        assertThat(jdbc.sql("select count(*) from workflow_history where event = 'TASK_APPROVED'").query(Long.class)
                .single()).isOne();
        assertThat(jdbc.sql("select count(*) from workflow_history where event = 'APPROVED'").query(Long.class)
                .single()).isOne();

        start(UUID.randomUUID(), "REC-2", Map.of("amount", 10));
        String second = taskOf(buyer, "REC-2");
        assertThat(atOnce(6, i -> decide(buyer, second, "APPROVE", null).statusCode())).containsOnly(200);
        assertThat(OUTCOMES).hasSize(2);
    }

    /** When the module refuses the outcome, the decision is not saved: the record and its approval agree. */
    @Test
    void aRefusedOutcomeLeavesTheApprovalAsItWas() throws Exception {
        UUID record = UUID.randomUUID();
        start(record, "REC-1", Map.of("amount", 10));
        String check = taskOf(buyer, "REC-1");
        TestModules.ApprovableRecords.refuse = true;
        assertProblem(decide(buyer, check, "APPROVE", null), 422, "UNPROCESSABLE_CONTENT");
        assertProblem(decide(buyer, check, "REJECT", "No"), 422, "UNPROCESSABLE_CONTENT");
        assertThat(jdbc.sql("select status from workflow_tasks").query(String.class).single()).isEqualTo("OPEN");
        assertThat(approvals.latest(requester.caller().organizationId(), SUBJECT, record).orElseThrow().status())
                .isEqualTo(ApprovalStatus.RUNNING);
        assertThat(jdbc.sql("select count(*) from workflow_history").query(Long.class).single()).isEqualTo(2);

        TestModules.ApprovableRecords.refuse = false;
        assertThat(json(ok(decide(buyer, check, "APPROVE", null))).get("status").asString()).isEqualTo("APPROVED");
        assertThat(OUTCOMES).hasSize(1);
    }

    @Test
    void approvalsAreSeenByTheirPeopleAndTheirOrganizationOnly() throws Exception {
        ApprovalInstance started = start(UUID.randomUUID(), "REC-1", Map.of("amount", 10));
        String check = taskOf(buyer, "REC-1");
        ok(get(app, INSTANCES + started.id(), buyer.token()));
        ok(get(app, INSTANCES + started.id(), requester.token()));
        assertProblem(get(app, INSTANCES + started.id(), outsider.token()), 404, "NOT_FOUND");
        assertThat(get(app, "/api/v1/workflow/instances", buyer.token()).statusCode()).isEqualTo(403);
        assertThat(json(ok(get(app, "/api/v1/workflow/instances?subjectType=" + SUBJECT, admin))).get("items"))
                .singleElement().satisfies(item -> {
                    assertThat(item.get("currentStep").asString()).isEqualTo("Step check");
                    assertThat(item.get("startedBy").asString()).isEqualTo(requester.caller().username());
                });

        UUID other = UUID.randomUUID();
        jdbc.sql("insert into organizations values (:id, :code, 'Other', true, now(), now())")
                .param("id", other).param("code", "other-" + other.toString().substring(0, 8)).update();
        Person stranger = person(null, buyerRole);
        jdbc.sql("update user_organizations set organization_id = :organization where user_id = :user")
                .param("organization", other).param("user", stranger.caller().id()).update();
        String strangerToken = token(app, stranger.caller().username());
        assertProblem(get(app, INSTANCES + started.id(), strangerToken), 404, "NOT_FOUND");
        assertProblem(call(app, "POST", TASKS + "/" + check + "/decision", strangerToken,
                Map.of("decision", "APPROVE")), 404, "NOT_FOUND");
        assertThat(json(ok(get(app, TASKS, strangerToken))).get("items")).isEmpty();

        // History is kept for good.
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> jdbc.sql("update workflow_history set comment = 'changed'").update())
                .hasMessageContaining("Workflow history cannot be changed or deleted");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.sql("delete from workflow_history").update())
                .hasMessageContaining("Workflow history cannot be changed or deleted");
    }

    private static void publish(List<Map<String, Object>> steps) throws Exception {
        JsonNode flows = json(ok(get(app, FLOWS, admin)));
        String id;
        if (flows.get("items").isEmpty()) {
            id = json(ok(call(app, "POST", FLOWS, admin, Map.of("key", "records", "name", "Records",
                    "subjectType", SUBJECT, "steps", steps)), 201)).get("id").asString();
        } else {
            id = flows.get("items").get(0).get("id").asString();
            ok(call(app, "PUT", FLOWS + "/" + id + "/draft", admin, Map.of("steps", steps)));
        }
        int revision = json(ok(get(app, FLOWS + "/" + id, admin))).get("versions").get(0).get("number").asInt();
        int seen = json(ok(get(app, FLOWS + "/" + id + "/versions/" + revision, admin))).get("revision").asInt();
        ok(call(app, "POST", FLOWS + "/" + id + "/draft/publish", admin, Map.of("revision", seen)));
    }

    private static ApprovalInstance start(UUID record, String reference, Map<String, Object> facts) {
        return transaction.execute(status -> approvals.start(requester.caller(),
                new ApprovalRequest(SUBJECT, record, reference, facts)));
    }

    private static HttpResponse<String> decide(Person person, String task, String decision, String comment)
            throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("decision", decision));
        if (comment != null) {
            body.put("comment", comment);
        }
        return call(app, "POST", TASKS + "/" + task + "/decision", person.token(), body);
    }

    private static List<String> references(Person person) throws Exception {
        return json(ok(get(app, TASKS, person.token()))).get("items").valueStream()
                .map(task -> task.get("reference").asString()).toList();
    }

    private static String taskOf(Person person, String reference) throws Exception {
        return json(ok(get(app, TASKS, person.token()))).get("items").valueStream()
                .filter(task -> task.get("reference").asString().equals(reference))
                .map(task -> task.get("id").asString()).findFirst().orElseThrow();
    }

    private static List<String> states(JsonNode instance) {
        return instance.get("steps").valueStream()
                .map(step -> step.get("key").asString() + " " + step.get("state").asString()).toList();
    }

    private static List<String> events(JsonNode instance) {
        return instance.get("history").valueStream().map(event -> event.get("event").asString()
                + (event.get("stepKey").isNull() ? "" : " " + event.get("stepKey").asString())).toList();
    }

    private static Map<String, Object> step(String key, String approval, List<Map<String, Object>> assignees,
            Map<String, Object> condition) {
        Map<String, Object> step = new HashMap<>(Map.of("key", key, "name", "Step " + key, "approval", approval,
                "assignees", assignees));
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

    interface Attempt<T> {
        T run(int index) throws Exception;
    }

    private static <T> List<T> atOnce(int times, Attempt<T> work) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(times);
        try {
            CountDownLatch ready = new CountDownLatch(times);
            List<Future<T>> futures = new ArrayList<>();
            for (int i = 0; i < times; i++) {
                int index = i;
                Callable<T> call = () -> {
                    ready.countDown();
                    ready.await();
                    return work.run(index);
                };
                futures.add(pool.submit(call));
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

    /** A user with one role, in the admin's organization. */
    private static Person person(String username, String roleId) throws Exception {
        String name = username != null ? username : "user-" + UUID.randomUUID().toString().substring(0, 8);
        String id = json(ok(call(app, "POST", "/api/v1/platform/users", admin,
                Map.of("username", name, "email", name + "@example.com", "password", PASSWORD)), 201))
                .get("id").asString();
        ok(call(app, "PUT", "/api/v1/platform/users/" + id + "/roles", admin, Map.of("roleIds", List.of(roleId))));
        Caller caller = jdbc.sql("select u.id, u.username, o.organization_id from users u join user_organizations o on o.user_id = u.id where u.id = :id")
                .param("id", UUID.fromString(id)).query(Caller.class).single();
        return new Person(caller, token(app, name));
    }

    private static HttpResponse<String> ok(HttpResponse<String> response) {
        return ok(response, 200);
    }

    private static HttpResponse<String> ok(HttpResponse<String> response, int status) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        return response;
    }
}
