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
import com.medusa.modules.workflow.service.Deadlines;
import com.medusa.testmodules.TestModules;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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

/** Due times: a late step escalates once or rejects the approval once (V2 Phase 10, Step 3). */
@Testcontainers(disabledWithoutDocker = true)
class WorkflowDeadlineIT {

    private static final String FLOWS = "/api/v1/workflow/definitions";
    private static final String TASKS = "/api/v1/workflow/tasks";
    private static final String SUBJECT = TestModules.ApprovableRecords.SUBJECT;
    private static final List<ApprovalOutcome> OUTCOMES = TestModules.ApprovableRecords.OUTCOMES;
    private static final Duration HOUR = Duration.ofHours(1);

    @Container
    static final PostgreSQLContainer POSTGRES = TestInstance.postgres();

    private static ConfigurableApplicationContext app;
    private static JdbcClient jdbc;
    private static String admin;
    private static WorkflowApprovals approvals;
    private static Deadlines deadlines;
    private static TransactionTemplate transaction;
    private static Person requester;
    private static Person buyer;
    private static Person boss;
    private static Person chief;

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
        deadlines = app.getBean(Deadlines.class);
        transaction = app.getBean(TransactionTemplate.class);
        String buyerRole = createRole(app, "buyer", "sample.record.read");
        String plain = createRole(app, "clerk", "sample.record.read");
        requester = person(null, plain);
        buyer = person(null, buyerRole);
        boss = person("boss", plain);
        chief = person("chief", plain);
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
        OUTCOMES.clear();
        TestModules.ApprovableRecords.refuse = false;
    }

    @AfterEach
    void reset() {
        TestModules.ApprovableRecords.refuse = false;
    }

    @Test
    void aLateStepEscalatesOnceAndALateLastStepRejects() throws Exception {
        publish(List.of(
                step("check", "ANY", List.of(role("buyer")), deadline(24, "ESCALATE", person("boss"))),
                step("final", "ANY", List.of(person("chief")), deadline(48, "REJECT", null))));
        Instant started = Instant.now();
        ApprovalInstance approval = start(UUID.randomUUID(), "REC-1");
        JsonNode task = json(ok(get(app, TASKS, buyer.token()))).get("items").get(0);
        assertThat(Duration.between(started, Instant.parse(task.get("dueAt").asString())))
                .isBetween(Duration.ofHours(24).minusMinutes(1), Duration.ofHours(24).plusMinutes(1));

        assertThat(deadlines.handleDue(started.plus(HOUR.multipliedBy(23)))).isZero();
        assertThat(deadlines.handleDue(started.plus(HOUR.multipliedBy(25)))).isOne();
        assertThat(deadlines.handleDue(started.plus(HOUR.multipliedBy(25)))).isZero();
        // The escalation has no due time of its own: a step escalates once.
        assertThat(deadlines.handleDue(started.plus(HOUR.multipliedBy(500)))).isZero();

        assertThat(json(ok(get(app, TASKS, buyer.token()))).get("items")).isEmpty();
        JsonNode escalated = json(ok(get(app, TASKS, boss.token()))).get("items").get(0);
        assertThat(escalated.get("escalation").asBoolean()).isTrue();
        assertThat(escalated.get("dueAt").isNull()).isTrue();
        JsonNode moved = json(ok(decide(boss, escalated.get("id").asString(), "APPROVE")));
        assertThat(moved.get("steps").get(0).get("tasks").valueStream()
                .map(each -> each.get("assigneeValue").asString() + " " + each.get("status").asString()))
                .containsExactly("buyer ESCALATED", "boss APPROVED");
        assertThat(events(moved)).containsExactly("STARTED", "STEP_STARTED check", "STEP_ESCALATED check",
                "TASK_APPROVED check", "STEP_APPROVED check", "STEP_STARTED final");
        assertThat(moved.get("history").get(2).get("comment").asString())
                .isEqualTo("Not decided within 24 hours; now with boss.");

        // The last step started now: it rejects 48 hours from now, once, and the module is told.
        Instant second = Instant.now();
        assertThat(deadlines.handleDue(second.plus(HOUR.multipliedBy(47)))).isZero();
        assertThat(deadlines.handleDue(second.plus(HOUR.multipliedBy(49)))).isOne();
        assertThat(deadlines.handleDue(second.plus(HOUR.multipliedBy(49)))).isZero();
        assertThat(approvals.latest(requester.caller().organizationId(), SUBJECT, approval.subjectId()).orElseThrow()
                .status()).isEqualTo(ApprovalStatus.REJECTED);
        assertThat(OUTCOMES).singleElement().satisfies(outcome -> {
            assertThat(outcome.status()).isEqualTo(ApprovalStatus.REJECTED);
            assertThat(outcome.decidedBy()).isNull();
            assertThat(outcome.comment()).isEqualTo("Not decided within 48 hours.");
        });
        JsonNode rejected = json(ok(get(app, "/api/v1/workflow/instances/" + approval.id(), admin)));
        assertThat(events(rejected)).endsWith("STEP_TIMED_OUT final", "REJECTED final");
        assertThat(json(ok(get(app, TASKS, chief.token()))).get("items")).isEmpty();
    }

    /** ALL: the buyer approved, the boss did not in time; the chief's approval now decides the step. */
    @Test
    void anEscalationDecidesTheStepAlone() throws Exception {
        publish(List.of(step("finance", "ALL", List.of(role("buyer"), person("boss")),
                deadline(8, "ESCALATE", person("chief")))));
        Instant started = Instant.now();
        start(UUID.randomUUID(), "REC-1");
        ok(decide(buyer, taskOf(buyer), "APPROVE"));
        assertThat(deadlines.handleDue(started.plus(HOUR.multipliedBy(9)))).isOne();
        assertThat(json(ok(get(app, TASKS, boss.token()))).get("items")).isEmpty();
        JsonNode done = json(ok(decide(chief, taskOf(chief), "APPROVE")));
        assertThat(done.get("status").asString()).isEqualTo("APPROVED");
        assertThat(OUTCOMES).singleElement()
                .satisfies(outcome -> assertThat(outcome.decidedBy().id()).isEqualTo(chief.caller().id()));
    }

    /** Six checks at once, as on six installations: one escalation. */
    @Test
    void checksAtOnceEscalateOnce() throws Exception {
        publish(List.of(step("check", "ANY", List.of(role("buyer")), deadline(1, "ESCALATE", person("boss")))));
        Instant later = Instant.now().plus(HOUR.multipliedBy(2));
        for (int i = 0; i < 3; i++) {
            start(UUID.randomUUID(), "REC-" + i);
        }
        ExecutorService pool = Executors.newFixedThreadPool(6);
        try {
            CountDownLatch ready = new CountDownLatch(6);
            List<Future<Integer>> runs = new ArrayList<>();
            for (int i = 0; i < 6; i++) {
                runs.add(pool.submit(() -> {
                    ready.countDown();
                    ready.await();
                    return deadlines.handleDue(later);
                }));
            }
            int changed = 0;
            for (Future<Integer> run : runs) {
                changed += run.get();
            }
            assertThat(changed).isEqualTo(3);
        } finally {
            pool.shutdownNow();
        }
        assertThat(jdbc.sql("select count(*) from workflow_tasks where escalation").query(Long.class).single())
                .isEqualTo(3);
        assertThat(jdbc.sql("select count(*) from workflow_history where event = 'STEP_ESCALATED'").query(Long.class)
                .single()).isEqualTo(3);
        assertThat(json(ok(get(app, TASKS, boss.token()))).get("items")).hasSize(3);
    }

    /** The module refuses the rejection: the approval stays, and the next check tries again. */
    @Test
    void aRefusedTimeoutIsTriedAgain() throws Exception {
        publish(List.of(step("check", "ANY", List.of(role("buyer")), deadline(1, "REJECT", null))));
        UUID record = UUID.randomUUID();
        start(record, "REC-1");
        Instant later = Instant.now().plus(HOUR.multipliedBy(2));
        TestModules.ApprovableRecords.refuse = true;
        assertThat(deadlines.handleDue(later)).isZero();
        assertThat(approvals.latest(requester.caller().organizationId(), SUBJECT, record).orElseThrow().status())
                .isEqualTo(ApprovalStatus.RUNNING);
        assertThat(jdbc.sql("select count(*) from workflow_history").query(Long.class).single()).isEqualTo(2);

        TestModules.ApprovableRecords.refuse = false;
        assertThat(deadlines.handleDue(later)).isOne();
        assertThat(OUTCOMES).hasSize(1);

        // Without the workflow module, nothing is checked.
        start(UUID.randomUUID(), "REC-2");
        ok(call(app, "POST", "/api/v1/platform/modules/medusa-workflow/deactivate", admin, null));
        try {
            assertThat(deadlines.handleDue(later)).isZero();
        } finally {
            ok(call(app, "POST", "/api/v1/platform/modules/medusa-workflow/activate", admin, null));
        }
        assertThat(deadlines.handleDue(later)).isOne();
    }

    @Test
    void deadlinesThatDoNotFitAreRefused() throws Exception {
        assertRefused(deadline(4, "ESCALATE", null), "escalating needs someone to escalate to");
        assertRefused(deadline(4, "REJECT", person("boss")), "rejects when late escalates to no one");
        assertRefused(deadline(4, "ESCALATE", person("nobody")), "there is no active user 'nobody'");
        assertProblem(call(app, "POST", FLOWS, admin, Map.of("key", "x", "name", "X", "subjectType", SUBJECT,
                "steps", List.of(step("a", "ANY", List.of(role("buyer")), deadline(0, "REJECT", null))))), 400,
                "VALIDATION_FAILED");
    }

    private static void assertRefused(Map<String, Object> deadline, String problem) throws Exception {
        HttpResponse<String> response = call(app, "POST", FLOWS, admin, Map.of("key", "x", "name", "X",
                "subjectType", SUBJECT, "steps", List.of(step("a", "ANY", List.of(role("buyer")), deadline))));
        assertProblem(response, 422, "UNPROCESSABLE_CONTENT");
        assertThat(json(response).get("detail").asString()).contains(problem);
    }

    private static void publish(List<Map<String, Object>> steps) throws Exception {
        String id = json(ok(call(app, "POST", FLOWS, admin, Map.of("key", "records", "name", "Records",
                "subjectType", SUBJECT, "steps", steps)), 201)).get("id").asString();
        ok(call(app, "POST", FLOWS + "/" + id + "/draft/publish", admin, Map.of("revision", 1)));
    }

    private static ApprovalInstance start(UUID record, String reference) {
        return transaction.execute(status -> approvals.start(requester.caller(),
                new ApprovalRequest(SUBJECT, record, reference, Map.of("amount", 10))));
    }

    private static HttpResponse<String> decide(Person person, String task, String decision) throws Exception {
        return call(app, "POST", TASKS + "/" + task + "/decision", person.token(), Map.of("decision", decision));
    }

    private static String taskOf(Person person) throws Exception {
        return json(ok(get(app, TASKS, person.token()))).get("items").get(0).get("id").asString();
    }

    private static List<String> events(JsonNode instance) {
        return instance.get("history").valueStream().map(event -> event.get("event").asString()
                + (event.get("stepKey").isNull() ? "" : " " + event.get("stepKey").asString())).toList();
    }

    private static Map<String, Object> step(String key, String approval, List<Map<String, Object>> assignees,
            Map<String, Object> deadline) {
        Map<String, Object> step = new HashMap<>(Map.of("key", key, "name", "Step " + key, "approval", approval,
                "assignees", assignees));
        if (deadline != null) {
            step.put("deadline", deadline);
        }
        return step;
    }

    private static Map<String, Object> deadline(int hours, String action, Map<String, Object> escalateTo) {
        Map<String, Object> deadline = new HashMap<>(Map.of("hours", hours, "action", action));
        if (escalateTo != null) {
            deadline.put("escalateTo", escalateTo);
        }
        return deadline;
    }

    private static Map<String, Object> role(String code) {
        return Map.of("type", "ROLE", "value", code);
    }

    private static Map<String, Object> person(String username) {
        return Map.of("type", "USER", "value", username);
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
