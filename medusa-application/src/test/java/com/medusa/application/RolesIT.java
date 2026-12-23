package com.medusa.application;

import static com.medusa.application.TestApi.PASSWORD;
import static com.medusa.application.TestApi.assertProblem;
import static com.medusa.application.TestApi.call;
import static com.medusa.application.TestApi.get;
import static com.medusa.application.TestApi.json;
import static com.medusa.application.TestApi.token;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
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

/** Roles made in the app, per organization, and nobody gaining rights through them (V2 Phase 11, Step 1). */
@Testcontainers(disabledWithoutDocker = true)
class RolesIT {

    private static final String ROLES = "/api/v1/platform/roles";
    private static final String USERS = "/api/v1/platform/users";
    private static final String FLOWS = "/api/v1/workflow/definitions";
    private static final String RULES = "/api/v1/rules";
    private static final String READ = "procurement.order.read";
    private static final String MANAGE = "procurement.order.manage";
    private static final String APPROVE = "procurement.order.approve";

    @Container
    static final PostgreSQLContainer POSTGRES = TestInstance.postgres();

    private static ConfigurableApplicationContext app;
    private static JdbcClient jdbc;
    private static String admin;
    private static String adminRole;

    @BeforeAll
    static void start() throws Exception {
        app = TestInstance.startDevelopment(POSTGRES, "acme");
        jdbc = app.getBean(JdbcClient.class);
        admin = token(app);
        for (String module : List.of("medusa-warehouse", "medusa-inventory", "medusa-supplier", "medusa-procurement",
                "medusa-workflow", "medusa-rules")) {
            ok(call(app, "POST", "/api/v1/platform/modules/" + module + "/activate", admin, null));
        }
        adminRole = jdbc.sql("select id::text from roles where code = 'platform-administrator'")
                .query(String.class).single();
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
        jdbc.sql("truncate rules_rule_history, rules_rules").update();
        jdbc.sql("delete from user_roles where role_id in (select id from roles where organization_id is not null)")
                .update();
        jdbc.sql("delete from role_permissions where role_id in (select id from roles where organization_id is not null)")
                .update();
        jdbc.sql("delete from roles where organization_id is not null").update();
    }

    @Test
    void rolesAreMadeChangedAndDeletedOnlyWhenNothingNeedsThem() throws Exception {
        JsonNode groups = json(ok(get(app, ROLES + "/permissions", admin)));
        JsonNode platform = groups.get(0);
        assertThat(platform.get("moduleId").asString()).isEqualTo("platform");
        assertThat(platform.get("permissions").valueStream()
                .filter(item -> item.get("key").asString().equals("platform.role.manage"))
                .findFirst().orElseThrow().get("held").asBoolean()).isTrue();
        assertThat(groups.valueStream().map(group -> group.get("moduleId").asString()))
                .contains("medusa-procurement", "medusa-workflow");

        JsonNode buyer = json(created(admin, role("buyer", "Buyer", READ, MANAGE)));
        assertThat(buyer.get("builtIn").asBoolean()).isFalse();
        assertThat(buyer.get("permissions").valueStream().map(JsonNode::asString)).containsExactly(MANAGE, READ);
        String id = buyer.get("id").asString();

        assertProblem(call(app, "POST", ROLES, admin, role("buyer", "Again", READ)), 409, "ROLE_CODE_TAKEN");
        assertProblem(call(app, "POST", ROLES, admin, role("platform-administrator", "Mine", READ)), 409,
                "ROLE_CODE_TAKEN");
        assertProblem(call(app, "POST", ROLES, admin, role("Bad Code", "Bad", READ)), 400, "VALIDATION_FAILED");
        assertProblem(call(app, "POST", ROLES, admin, role("odd", "Odd", "nobody.has.this")), 400,
                "UNKNOWN_PERMISSION");

        JsonNode list = json(ok(get(app, ROLES, admin)));
        assertThat(list.valueStream().map(item -> item.get("code").asString() + ":" + item.get("builtIn").asBoolean()))
                .containsExactly("buyer:false", "platform-administrator:true");
        assertProblem(call(app, "PUT", ROLES + "/" + adminRole, admin, change("Mine", READ)), 409, "BUILT_IN_ROLE");
        assertProblem(call(app, "DELETE", ROLES + "/" + adminRole, admin, null), 409, "BUILT_IN_ROLE");

        JsonNode changed = json(ok(call(app, "PUT", ROLES + "/" + id, admin, change("Purchaser", READ, MANAGE, APPROVE))));
        assertThat(changed.get("name").asString()).isEqualTo("Purchaser");
        assertThat(changed.get("permissions")).hasSize(3);

        // Held by someone: refused. The person gets the role's permissions at once.
        String sam = user("sam", id);
        assertThat(json(ok(get(app, ROLES + "/" + id, admin))).get("holders").valueStream().map(JsonNode::asString))
                .containsExactly("sam");
        assertThat(json(ok(get(app, "/api/v1/auth/me", sam))).get("permissions").valueStream().map(JsonNode::asString))
                .contains(APPROVE);
        assertProblem(call(app, "DELETE", ROLES + "/" + id, admin, null), 409, "ROLE_IN_USE");
        ok(call(app, "PUT", USERS + "/" + userId("sam") + "/roles", admin, Map.of("roleIds", List.of())));

        // Named by a draft flow and by a rule that is off: refused, saying where.
        String flow = id(ok(call(app, "POST", FLOWS, admin, Map.of("key", "orders", "name", "Orders", "subjectType",
                "procurement.purchase-order", "steps", List.of(Map.of("key", "buy", "name", "Buyers", "approval", "ANY",
                        "assignees", List.of(Map.of("type", "ROLE", "value", "buyer")))))), 201));
        String rule = id(ok(call(app, "POST", RULES, admin, Map.of("key", "ask", "name", "Ask buyers", "point",
                "procurement.purchase-order.approve", "priority", 1, "action", "REQUIRE_ROLE", "role", "buyer",
                "message", "Buyers approve this.")), 201));
        HttpResponse<String> named = call(app, "DELETE", ROLES + "/" + id, admin, null);
        assertProblem(named, 409, "ROLE_IN_USE");
        assertThat(json(named).get("detail").asString())
                .contains("Approval flow Orders, version 1").contains("Business rule Ask buyers");
        ok(call(app, "DELETE", FLOWS + "/" + flow, admin, null), 204);
        ok(call(app, "DELETE", RULES + "/" + rule, admin, null), 204);

        ok(call(app, "DELETE", ROLES + "/" + id, admin, null), 204);
        assertProblem(get(app, ROLES + "/" + id, admin), 404, "ROLE_NOT_FOUND");
        assertThat(jdbc.sql("select action from audit_events where target = :target order by created_at")
                .param("target", "role:" + id).query(String.class).list())
                .containsExactly("role.created", "role.changed", "role.deleted");
    }

    @Test
    void nobodyGainsRightsThroughRoles() throws Exception {
        String keeperRole = id(created(admin, role("role-keeper", "Role keeper", "platform.role.read",
                "platform.role.manage", "platform.user.read", "platform.user.assign-roles", READ)));
        String keeper = user("keeper", keeperRole);
        String approvers = id(created(admin, role("approvers", "Approvers", READ, APPROVE)));
        user("sam2");

        assertProblem(call(app, "POST", ROLES, keeper, role("sneaky", "Sneaky", READ, APPROVE)), 403,
                "PERMISSION_NOT_HELD");
        String readers = id(created(keeper, role("readers", "Readers", READ)));
        assertProblem(call(app, "PUT", ROLES + "/" + keeperRole, keeper, change("Role keeper", "platform.role.read",
                "platform.role.manage", "platform.user.read", "platform.user.assign-roles", READ, APPROVE)), 403,
                "PERMISSION_NOT_HELD");
        // Renaming a role that holds more than the caller is fine: no permission changes.
        ok(call(app, "PUT", ROLES + "/" + approvers, admin, change("Approvers", READ, APPROVE)));

        String samId = userId("sam2");
        assertProblem(call(app, "PUT", USERS + "/" + samId + "/roles", keeper, Map.of("roleIds", List.of(adminRole))),
                403, "PERMISSION_NOT_HELD");
        assertProblem(call(app, "PUT", USERS + "/" + samId + "/roles", keeper, Map.of("roleIds", List.of(approvers))),
                403, "PERMISSION_NOT_HELD");
        assertProblem(call(app, "PUT", USERS + "/" + userId("keeper") + "/roles", keeper,
                Map.of("roleIds", List.of(keeperRole, readers))), 403, "OWN_ROLES");
        ok(call(app, "PUT", USERS + "/" + samId + "/roles", keeper, Map.of("roleIds", List.of(readers))));

        // Taking away a role whose permissions the caller lacks is refused too.
        ok(call(app, "PUT", USERS + "/" + samId + "/roles", admin, Map.of("roleIds", List.of(readers, approvers))));
        assertProblem(call(app, "PUT", USERS + "/" + samId + "/roles", keeper, Map.of("roleIds", List.of(readers))),
                403, "PERMISSION_NOT_HELD");
        ok(call(app, "PUT", USERS + "/" + samId + "/roles", admin, Map.of("roleIds", List.of())));
        assertProblem(call(app, "DELETE", ROLES + "/" + approvers, keeper, null), 403, "PERMISSION_NOT_HELD");
        ok(call(app, "DELETE", ROLES + "/" + readers, keeper, null), 204);

        String reader = user("reader", id(created(admin, role("role-reader", "Role reader", "platform.role.read"))));
        ok(get(app, ROLES, reader));
        assertProblem(call(app, "POST", ROLES, reader, role("mine", "Mine")), 403, "ACCESS_DENIED");
        assertThat(get(app, ROLES, user("nobody")).statusCode()).isEqualTo(403);
    }

    @Test
    void otherOrganizationsNeitherSeeNorUseEachOthersRoles() throws Exception {
        String approver = id(created(admin, role("po-approver", "PO approver", READ)));
        UUID other = UUID.randomUUID();
        jdbc.sql("insert into organizations values (:id, :code, 'Other', true, now(), now())")
                .param("id", other).param("code", "other-" + other.toString().substring(0, 8)).update();
        String stranger = user("stranger", adminRole);
        user("helper");
        jdbc.sql("update user_organizations set organization_id = :organization where user_id in (:users)")
                .param("organization", other).param("users", List.of(UUID.fromString(userId("stranger")),
                        UUID.fromString(userId("helper")))).update();
        stranger = token(app, "stranger");

        assertThat(json(ok(get(app, ROLES, stranger))).valueStream().map(item -> item.get("code").asString()))
                .containsExactly("platform-administrator");
        assertProblem(get(app, ROLES + "/" + approver, stranger), 404, "ROLE_NOT_FOUND");
        assertProblem(call(app, "PUT", ROLES + "/" + approver, stranger, change("Mine", READ)), 404, "ROLE_NOT_FOUND");
        assertProblem(call(app, "DELETE", ROLES + "/" + approver, stranger, null), 404, "ROLE_NOT_FOUND");
        assertProblem(call(app, "PUT", USERS + "/" + userId("helper") + "/roles", stranger,
                Map.of("roleIds", List.of(approver))), 400, "UNKNOWN_ROLE");

        // The same code in the other organization is another role; flows find each organization's own.
        String theirs = id(created(stranger, role("po-approver", "Their approver", READ)));
        assertThat(theirs).isNotEqualTo(approver);
        String only = id(created(stranger, role("only-theirs", "Only theirs", READ)));
        assertProblem(call(app, "POST", FLOWS, admin, flow("only-theirs")), 422, "UNPROCESSABLE_CONTENT");
        ok(call(app, "POST", FLOWS, stranger, flow("only-theirs")), 201);
        ok(call(app, "DELETE", ROLES + "/" + approver, admin, null), 204);
        assertThat(json(ok(get(app, ROLES + "/" + theirs, stranger))).get("name").asString()).isEqualTo("Their approver");
        assertProblem(call(app, "DELETE", ROLES + "/" + only, stranger, null), 409, "ROLE_IN_USE");
    }

    /** A role deleted while it is being given: one of the two wins, and nobody holds a deleted role. */
    @Test
    void aRoleDeletedWhileBeingGivenIsEitherGivenOrGone() throws Exception {
        String samId = userId(user("sam4"));
        for (int round = 0; round < 4; round++) {
            String id = id(created(admin, role("short-lived-" + round, "Short lived", READ)));
            List<Callable<HttpResponse<String>>> both = List.of(
                    () -> call(app, "PUT", USERS + "/" + samId + "/roles", admin, Map.of("roleIds", List.of(id))),
                    () -> call(app, "DELETE", ROLES + "/" + id, admin, null));
            ExecutorService pool = Executors.newFixedThreadPool(2);
            List<Integer> statuses = new ArrayList<>();
            try {
                for (Future<HttpResponse<String>> answer : pool.invokeAll(both)) {
                    statuses.add(answer.get(60, TimeUnit.SECONDS).statusCode());
                }
            } finally {
                pool.shutdownNow();
            }
            assertThat(statuses).as("round " + round).isIn(List.of(200, 409), List.of(400, 204));
            long held = jdbc.sql("select count(*) from user_roles where role_id = cast(:id as uuid)").param("id", id)
                    .query(Long.class).single();
            long exists = jdbc.sql("select count(*) from roles where id = cast(:id as uuid)").param("id", id)
                    .query(Long.class).single();
            assertThat(held).isEqualTo(exists);
            ok(call(app, "PUT", USERS + "/" + samId + "/roles", admin, Map.of("roleIds", List.of())));
        }
    }

    private static Map<String, Object> flow(String roleCode) {
        return Map.of("key", "orders", "name", "Orders", "subjectType", "procurement.purchase-order", "steps",
                List.of(Map.of("key", "check", "name", "Check", "approval", "ANY",
                        "assignees", List.of(Map.of("type", "ROLE", "value", roleCode)))));
    }

    private static Map<String, Object> role(String code, String name, String... permissions) {
        Map<String, Object> role = new HashMap<>(change(name, permissions));
        role.put("code", code);
        return role;
    }

    private static Map<String, Object> change(String name, String... permissions) {
        return Map.of("name", name, "description", "Made by a test", "permissions", List.of(permissions));
    }

    /** A user of the admin's organization with the roles; returns their token. */
    private static String user(String name, String... roleIds) throws Exception {
        String id = id(ok(call(app, "POST", USERS, admin,
                Map.of("username", name, "email", name + "@example.com", "password", PASSWORD)), 201));
        if (roleIds.length > 0) {
            ok(call(app, "PUT", USERS + "/" + id + "/roles", admin, Map.of("roleIds", List.of(roleIds))));
        }
        return token(app, name);
    }

    /** The user ID of a username, or of the user a token belongs to. */
    private static String userId(String usernameOrToken) throws Exception {
        if (usernameOrToken.contains(".")) {
            return json(ok(get(app, "/api/v1/auth/me", usernameOrToken))).get("id").asString();
        }
        return jdbc.sql("select id::text from users where username = :name").param("name", usernameOrToken)
                .query(String.class).single();
    }

    private static HttpResponse<String> created(String token, Map<String, Object> body) throws Exception {
        return ok(call(app, "POST", ROLES, token, body), 201);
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
