package com.medusa.application;

import static com.medusa.application.TestApi.PASSWORD;
import static com.medusa.application.TestApi.assertProblem;
import static com.medusa.application.TestApi.call;
import static com.medusa.application.TestApi.get;
import static com.medusa.application.TestApi.json;
import static com.medusa.application.TestApi.login;
import static com.medusa.application.TestApi.request;
import static com.medusa.application.TestApi.send;
import static com.medusa.application.TestApi.token;
import static com.medusa.application.TestInstance.createRole;
import static org.assertj.core.api.Assertions.assertThat;

import com.medusa.core.organizations.entity.Organization;
import com.medusa.core.organizations.repository.OrganizationRepository;
import java.net.http.HttpResponse;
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

/** Exercises user and role administration over HTTP. Skipped when Docker is not available. */
@Testcontainers(disabledWithoutDocker = true)
class UserAdministrationIT {

    private static final String USERS = "/api/v1/platform/users";
    private static final String ROLES = "/api/v1/platform/roles";

    @Container
    static final PostgreSQLContainer POSTGRES = TestInstance.postgres();

    private static ConfigurableApplicationContext app;
    private static JdbcClient jdbc;

    private String admin;

    @BeforeAll
    static void startInstance() {
        app = TestInstance.startDevelopment(POSTGRES, "acme");
        jdbc = app.getBean(JdbcClient.class);
    }

    @AfterAll
    static void stopInstance() {
        if (app != null) {
            app.close();
        }
    }

    @BeforeEach
    void keepOnlyTheAdministrator() throws Exception {
        String others = "(select id from users where username <> 'admin')";
        jdbc.sql("delete from user_roles where user_id in " + others).update();
        jdbc.sql("delete from user_organizations where user_id in " + others).update();
        jdbc.sql("delete from users where username <> 'admin'").update();
        jdbc.sql("delete from organizations where code <> 'default'").update();
        jdbc.sql("delete from role_permissions where role_id in "
                + "(select id from roles where code <> 'platform-administrator')").update();
        jdbc.sql("delete from roles where code <> 'platform-administrator'").update();
        admin = token(app);
        jdbc.sql("delete from audit_events").update();
    }

    @Test
    void createdUserBelongsToTheCallersOrganizationAndCanLogIn() throws Exception {
        HttpResponse<String> created = create("Sam", "Sam@Example.com");

        assertThat(created.statusCode()).isEqualTo(201);
        JsonNode user = json(created);
        assertThat(user.get("username").asString()).isEqualTo("sam");
        assertThat(user.get("email").asString()).isEqualTo("sam@example.com");
        assertThat(user.get("active").asBoolean()).isTrue();
        assertThat(user.get("roles").isEmpty()).isTrue();
        assertThat(created.body().replace("passwordChangeRequired", "")).doesNotContainIgnoringCase("password")
                .doesNotContain("$2");
        assertThat(json(get(app, USERS + "/" + user.get("id").asString(), admin))).isEqualTo(user);
        // The administrator chose the password, so Sam must choose their own before anything else.
        assertThat(user.get("passwordChangeRequired").asBoolean()).isTrue();
        assertThat(json(login(app, "sam", PASSWORD)).get("passwordChangeRequired").asBoolean()).isTrue();

        JsonNode me = json(get(app, "/api/v1/auth/me", token(app, "sam")));
        assertThat(me.get("organization").get("code").asString()).isEqualTo("default");
        assertThat(me.get("permissions").isEmpty()).isTrue();
    }

    @Test
    void usersWithoutPermissionsAreDeniedEverywhere() throws Exception {
        String id = json(create("sam", "sam@example.com")).get("id").asString();
        String sam = token(app, "sam");
        jdbc.sql("delete from audit_events").update();

        assertProblem(get(app, ROLES, sam), 403, "ACCESS_DENIED");
        assertProblem(get(app, USERS, sam), 403, "ACCESS_DENIED");
        assertProblem(get(app, USERS + "/" + id, sam), 403, "ACCESS_DENIED");
        assertProblem(call(app, "POST", USERS, sam, newUser("eve", "eve@example.com")), 403, "ACCESS_DENIED");
        assertProblem(call(app, "POST", USERS + "/" + id + "/activate", sam, null), 403, "ACCESS_DENIED");
        assertProblem(call(app, "POST", USERS + "/" + id + "/deactivate", sam, null), 403, "ACCESS_DENIED");
        assertProblem(call(app, "PUT", USERS + "/" + id + "/roles", sam,
                Map.of("roleIds", List.of(administratorRoleId()))), 403, "ACCESS_DENIED");
        assertThat(auditActions()).isEmpty();
    }

    @Test
    void eachPermissionAllowsOnlyItsOwnOperation() throws Exception {
        String id = json(create("sam", "sam@example.com")).get("id").asString();
        String reader = createRole(app, "reader", "platform.user.read");
        assertThat(assignRoles(id, reader).statusCode()).isEqualTo(200);
        String sam = token(app, "sam");

        assertThat(get(app, USERS, sam).statusCode()).isEqualTo(200);
        assertProblem(get(app, ROLES, sam), 403, "ACCESS_DENIED");
        assertProblem(call(app, "POST", USERS, sam, newUser("eve", "eve@example.com")), 403, "ACCESS_DENIED");

        assertThat(assignRoles(id).statusCode()).isEqualTo(200);
        assertProblem(get(app, USERS, sam), 403, "ACCESS_DENIED");
    }

    @Test
    void usersOfAnotherOrganizationAreInvisible() throws Exception {
        String id = json(create("sam", "sam@example.com")).get("id").asString();
        Organization other = app.getBean(OrganizationRepository.class).save(new Organization("other", "Other"));
        jdbc.sql("update user_organizations set organization_id = :organization where user_id = :user::uuid")
                .param("organization", other.getId()).param("user", id).update();

        assertThat(usernames(get(app, USERS, admin))).containsExactly("admin");
        assertProblem(get(app, USERS + "/" + id, admin), 404, "USER_NOT_FOUND");
        assertProblem(call(app, "POST", USERS + "/" + id + "/deactivate", admin, null), 404, "USER_NOT_FOUND");
        assertProblem(call(app, "POST", USERS + "/" + id + "/activate", admin, null), 404, "USER_NOT_FOUND");
        assertProblem(assignRoles(id, administratorRoleId()), 404, "USER_NOT_FOUND");
        assertThat(jdbc.sql("select active from users where username = 'sam'").query(Boolean.class).single()).isTrue();
    }

    @Test
    void listIsSortedPagedAndShowsRoles() throws Exception {
        create("zoe", "zoe@example.com");
        create("ben", "ben@example.com");

        JsonNode first = json(get(app, USERS + "?page=0&size=2", admin));
        assertThat(first.get("totalItems").asInt()).isEqualTo(3);
        assertThat(first.get("items").get(0).get("username").asString()).isEqualTo("admin");
        assertThat(first.get("items").get(0).get("roles").get(0).asString()).isEqualTo("platform-administrator");
        assertThat(first.get("items").get(1).get("username").asString()).isEqualTo("ben");
        assertThat(usernames(get(app, USERS + "?page=1&size=2", admin))).containsExactly("zoe");
        assertProblem(get(app, USERS + "?size=1000", admin), 400, "BAD_REQUEST");
    }

    @Test
    void listCanBeSearchedAndSorted() throws Exception {
        create("zoe", "zoe@example.com");
        create("ben", "ben_x@example.com");

        assertThat(usernames(get(app, USERS + "?sort=username&direction=desc", admin)))
                .containsExactly("zoe", "ben", "admin");
        assertThat(usernames(get(app, USERS + "?search=ZO", admin))).containsExactly("zoe");
        assertThat(usernames(get(app, USERS + "?search=example.com", admin))).containsExactly("ben", "zoe");
        assertThat(usernames(get(app, USERS + "?search=n_x", admin))).containsExactly("ben");
        assertThat(usernames(get(app, USERS + "?search=%25", admin))).isEmpty();
        assertProblem(get(app, USERS + "?sort=passwordHash", admin), 400, "BAD_REQUEST");
        assertProblem(get(app, USERS + "?direction=up", admin), 400, "BAD_REQUEST");
    }

    @Test
    void deactivatedUserIsLockedOutUntilActivatedAgain() throws Exception {
        String id = json(create("sam", "sam@example.com")).get("id").asString();
        String sam = token(app, "sam");

        HttpResponse<String> deactivated = call(app, "POST", USERS + "/" + id + "/deactivate", admin, null);
        assertThat(json(deactivated).get("active").asBoolean()).isFalse();
        assertProblem(get(app, "/api/v1/auth/me", sam), 401, "UNAUTHENTICATED");
        assertProblem(login(app, "sam", PASSWORD), 401, "INVALID_CREDENTIALS");

        assertThat(call(app, "POST", USERS + "/" + id + "/activate", admin, null).statusCode()).isEqualTo(200);
        assertThat(get(app, "/api/v1/auth/me", sam).statusCode()).isEqualTo(200);
    }

    @Test
    void theLastActiveAdministratorCannotBeRemoved() throws Exception {
        String adminId = json(get(app, "/api/v1/auth/me", admin)).get("id").asString();

        assertProblem(call(app, "POST", USERS + "/" + adminId + "/deactivate", admin, null), 409, "LAST_ADMINISTRATOR");
        // Nobody changes their own roles (decision 55), so nobody removes the last administrator that way.
        assertProblem(assignRoles(adminId), 403, "OWN_ROLES");
        assertThat(get(app, USERS, admin).statusCode()).isEqualTo(200);
        assertThat(auditActions()).isEmpty();

        String samId = json(create("sam", "sam@example.com")).get("id").asString();
        assertThat(assignRoles(samId, administratorRoleId()).statusCode()).isEqualTo(200);
        assertThat(call(app, "PUT", USERS + "/" + adminId + "/roles", token(app, "sam"),
                Map.of("roleIds", List.of())).statusCode()).isEqualTo(200);
        assertProblem(get(app, USERS, admin), 403, "ACCESS_DENIED");

        // Put the administrator back for the other tests.
        assertThat(call(app, "PUT", USERS + "/" + adminId + "/roles", token(app, "sam"),
                Map.of("roleIds", List.of(administratorRoleId()))).statusCode()).isEqualTo(200);
    }

    @Test
    void invalidAndConflictingRequestsAreRejected() throws Exception {
        assertThat(create("sam", "sam@example.com").statusCode()).isEqualTo(201);

        assertProblem(create("SAM", "other@example.com"), 409, "USERNAME_TAKEN");
        assertProblem(create("other", "SAM@example.com"), 409, "EMAIL_TAKEN");
        assertProblem(create("no spaces", "other@example.com"), 400, "VALIDATION_FAILED");
        assertProblem(create("other", "not-an-email"), 400, "VALIDATION_FAILED");
        assertProblem(call(app, "POST", USERS, admin,
                Map.of("username", "other", "email", "o@example.com", "password", "short")), 400, "VALIDATION_FAILED");
        assertProblem(call(app, "POST", USERS, admin,
                Map.of("username", "other", "email", "o@example.com", "password", "é".repeat(40))),
                400, "PASSWORD_TOO_LONG");
        String samId = jdbc.sql("select id::text from users where username = 'sam'").query(String.class).single();
        assertProblem(assignRoles(samId, "00000000-0000-7000-8000-000000000000"), 400, "UNKNOWN_ROLE");
        assertProblem(call(app, "POST", USERS + "/not-a-uuid/activate", admin, null), 400, "BAD_REQUEST");
    }

    @Test
    void changesAreAuditedOnceWithActorAndTarget() throws Exception {
        String id = json(create("sam", "sam@example.com")).get("id").asString();
        for (int repeat = 0; repeat < 2; repeat++) {
            assignRoles(id, administratorRoleId());
        }
        for (int repeat = 0; repeat < 2; repeat++) {
            call(app, "POST", USERS + "/" + id + "/deactivate", admin, null);
        }
        call(app, "POST", USERS + "/" + id + "/activate", admin, null);

        assertThat(auditActions())
                .containsExactly("user.created", "user.roles-changed", "user.deactivated", "user.activated");
        assertThat(jdbc.sql("""
                select count(*) from audit_events a join users u on u.id = a.actor_id
                where u.username = 'admin' and a.target = :target and a.organization_id is not null
                  and a.correlation_id is not null""")
                .param("target", "user:" + id).query(Integer.class).single()).isEqualTo(4);
        assertThat(jdbc.sql("select detail from audit_events where action = 'user.roles-changed'")
                .query(String.class).single()).isEqualTo("added [platform-administrator], removed []");
    }

    @Test
    void apiDocumentationListsTheEndpoints() throws Exception {
        HttpResponse<String> docs = send(request(app, "/v3/api-docs").GET());
        assertThat(docs.statusCode()).isEqualTo(200);
        JsonNode paths = json(docs).get("paths");
        assertThat(paths.propertyNames()).contains(
                "/api/v1/auth/login", ROLES, USERS, USERS + "/{id}/activate", USERS + "/{id}/roles");
        assertThat(paths.get(USERS).get("get").get("parameters").toString()).doesNotContain("currentUser");
    }

    private HttpResponse<String> create(String username, String email) throws Exception {
        return call(app, "POST", USERS, admin, newUser(username, email));
    }

    private HttpResponse<String> assignRoles(String userId, String... roleIds) throws Exception {
        return call(app, "PUT", USERS + "/" + userId + "/roles", admin, Map.of("roleIds", List.of(roleIds)));
    }

    private static Map<String, String> newUser(String username, String email) {
        return Map.of("username", username, "email", email, "password", PASSWORD);
    }

    private static String administratorRoleId() {
        return jdbc.sql("select id::text from roles where code = 'platform-administrator'")
                .query(String.class).single();
    }

    private static List<String> auditActions() {
        return jdbc.sql("select action from audit_events where action like 'user.%' order by created_at, id")
                .query(String.class).list();
    }

    private static List<String> usernames(HttpResponse<String> response) {
        return json(response).get("items").valueStream().map(user -> user.get("username").asString()).toList();
    }
}
