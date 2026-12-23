package com.medusa.application;

import static com.medusa.application.TestApi.PASSWORD;
import static com.medusa.application.TestApi.assertProblem;
import static com.medusa.application.TestApi.call;
import static com.medusa.application.TestApi.get;
import static com.medusa.application.TestApi.json;
import static com.medusa.application.TestApi.login;
import static com.medusa.application.TestApi.token;
import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Field;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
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

/** Login limits, password changes and resets (V2 Phase 11, Step 2; decision 56). */
@Testcontainers(disabledWithoutDocker = true)
class AccountSecurityIT {

    private static final String USERS = "/api/v1/platform/users";
    private static final String ROLES = "/api/v1/platform/roles";
    private static final String PASSWORD_CHANGE = "/api/v1/auth/password";
    private static final String NEW_PASSWORD = "a brand new password";

    @Container
    static final PostgreSQLContainer POSTGRES = TestInstance.postgres();

    private static ConfigurableApplicationContext app;
    private static JdbcClient jdbc;
    private static String admin;

    @BeforeAll
    static void start() throws Exception {
        app = TestInstance.startDevelopment(POSTGRES, "acme");
        jdbc = app.getBean(JdbcClient.class);
    }

    @AfterAll
    static void stop() {
        if (app != null) {
            app.close();
        }
    }

    @BeforeEach
    void clean() throws Exception {
        forgetAddresses();
        String others = "(select id from users where username <> 'admin')";
        jdbc.sql("delete from user_roles where user_id in " + others).update();
        jdbc.sql("delete from user_organizations where user_id in " + others).update();
        jdbc.sql("delete from users where username <> 'admin'").update();
        jdbc.sql("delete from role_permissions where role_id in (select id from roles where organization_id is not null)")
                .update();
        jdbc.sql("delete from roles where organization_id is not null").update();
        jdbc.sql("update users set failed_logins = 0, lock_count = 0, locked_until = null").update();
        admin = token(app);
        jdbc.sql("delete from audit_events").update();
    }

    @Test
    void wrongPasswordsLockTheAccountForLongerEachTime() throws Exception {
        String id = user("sam");
        HttpResponse<String> unknown = login(app, "nobody-here", "wrong password");
        for (int attempt = 1; attempt <= 5; attempt++) {
            assertProblem(login(app, "sam", "wrong password " + attempt), 401, "INVALID_CREDENTIALS");
        }
        // Locked: the right password fails too, exactly as an unknown name does.
        HttpResponse<String> locked = login(app, "sam", PASSWORD);
        assertProblem(locked, 401, "INVALID_CREDENTIALS");
        assertThat(json(locked).get("detail")).isEqualTo(json(unknown).get("detail"));
        assertThat(minutesLocked(id)).isBetween(14L, 15L);
        assertThat(json(get(app, USERS + "/" + id, admin)).get("lockedUntil").isNull()).isFalse();
        // Wrong passwords while locked do not lengthen the lock.
        login(app, "sam", "wrong again");
        assertThat(minutesLocked(id)).isBetween(14L, 15L);

        expireLock(id);
        for (int attempt = 1; attempt <= 5; attempt++) {
            login(app, "sam", "wrong password " + attempt);
        }
        assertThat(minutesLocked(id)).isBetween(29L, 30L);

        // An administrator unlocks; a successful login starts the count again.
        assertThat(json(ok(call(app, "POST", USERS + "/" + id + "/unlock", admin, null))).get("lockedUntil").isNull())
                .isTrue();
        ok(login(app, "sam", PASSWORD));
        assertThat(jdbc.sql("select failed_logins || '/' || lock_count from users where username = 'sam'")
                .query(String.class).single()).isEqualTo("0/0");
        assertThat(auditActions()).contains("auth.account.locked", "user.unlocked");
        assertThat(jdbc.sql("select detail from audit_events where action = 'auth.login.failed' order by created_at")
                .query(String.class).list()).contains("wrong password", "account is locked");
    }

    @Test
    void theLockReachesTwentyFourHoursAtMost() throws Exception {
        String id = user("sam");
        jdbc.sql("update users set lock_count = 30 where username = 'sam'").update();
        for (int attempt = 1; attempt <= 5; attempt++) {
            login(app, "sam", "wrong password " + attempt);
        }
        assertThat(minutesLocked(id)).isBetween(24 * 60L - 1, 24 * 60L);
    }

    @Test
    void oneAddressTryingManyNamesIsMadeToWait() throws Exception {
        for (int attempt = 1; attempt <= 20; attempt++) {
            assertProblem(login(app, "guess-" + attempt, "wrong password"), 401, "INVALID_CREDENTIALS");
        }
        assertProblem(login(app, "admin", PASSWORD), 429, "TOO_MANY_ATTEMPTS");
        forgetAddresses();
        ok(login(app, "admin", PASSWORD));
    }

    @Test
    void changingYourPasswordLogsOutEverywhereElse() throws Exception {
        user("sam");
        String first = token(app, "sam");
        String other = token(app, "sam");
        Thread.sleep(1100);

        assertProblem(change(first, "wrong password", NEW_PASSWORD), 422, "WRONG_PASSWORD");
        assertProblem(change(first, PASSWORD, PASSWORD), 422, "SAME_PASSWORD");
        assertProblem(change(first, PASSWORD, "short"), 400, "VALIDATION_FAILED");
        assertProblem(change(first, PASSWORD, "é".repeat(40)), 400, "PASSWORD_TOO_LONG");
        HttpResponse<String> changed = ok(change(first, PASSWORD, NEW_PASSWORD));
        String fresh = json(changed).get("accessToken").asString();

        assertProblem(get(app, "/api/v1/auth/me", other), 401, "UNAUTHENTICATED");
        assertProblem(get(app, "/api/v1/auth/me", first), 401, "UNAUTHENTICATED");
        ok(get(app, "/api/v1/auth/me", fresh));
        assertProblem(login(app, "sam", PASSWORD), 401, "INVALID_CREDENTIALS");
        ok(login(app, "sam", NEW_PASSWORD));
        assertThat(auditActions()).contains("user.password-changed");
        // The wrong current password counted as a failed login; the successful login cleared it.
        assertThat(jdbc.sql("select failed_logins from users where username = 'sam'").query(Integer.class).single())
                .isZero();
    }

    @Test
    void aResetPasswordMustBeReplacedBeforeAnythingElse() throws Exception {
        String readers = id(ok(call(app, "POST", ROLES, admin, Map.of("code", "readers", "name", "Readers",
                "permissions", List.of("platform.user.read"))), 201));
        String id = user("sam", readers);
        String before = token(app, "sam");
        Thread.sleep(1100);
        jdbc.sql("update users set locked_until = now() + interval '1 hour' where username = 'sam'").update();

        JsonNode reset = json(ok(call(app, "POST", USERS + "/" + id + "/password", admin,
                Map.of("temporaryPassword", "a temporary password"))));
        assertThat(reset.get("passwordChangeRequired").asBoolean()).isTrue();
        assertThat(reset.get("lockedUntil").isNull()).isTrue();
        assertProblem(get(app, "/api/v1/auth/me", before), 401, "UNAUTHENTICATED");

        HttpResponse<String> loggedIn = ok(login(app, "sam", "a temporary password"));
        assertThat(json(loggedIn).get("passwordChangeRequired").asBoolean()).isTrue();
        String temporary = json(loggedIn).get("accessToken").asString();
        JsonNode me = json(ok(get(app, "/api/v1/auth/me", temporary)));
        assertThat(me.get("passwordChangeRequired").asBoolean()).isTrue();
        assertThat(me.get("permissions")).isEmpty();
        assertProblem(get(app, USERS, temporary), 403, "PASSWORD_CHANGE_REQUIRED");
        assertProblem(get(app, "/api/v1/platform/navigation", temporary), 403, "PASSWORD_CHANGE_REQUIRED");

        String fresh = json(ok(change(temporary, "a temporary password", NEW_PASSWORD))).get("accessToken").asString();
        ok(get(app, USERS, fresh));
        assertThat(json(ok(get(app, "/api/v1/auth/me", fresh))).get("passwordChangeRequired").asBoolean()).isFalse();
        assertThat(auditActions()).contains("user.password-reset", "user.password-changed");
    }

    @Test
    void nobodyResetsTheirOwnPasswordOrAStrongerAccount() throws Exception {
        String helpers = id(ok(call(app, "POST", ROLES, admin, Map.of("code", "helpers", "name", "Helpers",
                "permissions", List.of("platform.user.read", "platform.user.reset-password"))), 201));
        user("helper", helpers);
        String helper = token(app, "helper");
        String samId = user("sam");
        String adminId = json(ok(get(app, "/api/v1/auth/me", admin))).get("id").asString();

        assertProblem(call(app, "POST", USERS + "/" + adminId + "/password", admin,
                Map.of("temporaryPassword", "a temporary password")), 403, "OWN_PASSWORD");
        assertProblem(call(app, "POST", USERS + "/" + adminId + "/password", helper,
                Map.of("temporaryPassword", "a temporary password")), 403, "PERMISSION_NOT_HELD");
        ok(login(app, "admin", PASSWORD));
        ok(call(app, "POST", USERS + "/" + samId + "/password", helper,
                Map.of("temporaryPassword", "a temporary password")));
        assertProblem(call(app, "POST", USERS + "/" + samId + "/unlock", helper, null), 403, "ACCESS_DENIED");
        assertProblem(call(app, "POST", USERS + "/" + samId + "/password", admin,
                Map.of("temporaryPassword", "short")), 400, "VALIDATION_FAILED");
    }

    private static HttpResponse<String> change(String token, String current, String next) throws Exception {
        return call(app, "POST", PASSWORD_CHANGE, token, Map.of("currentPassword", current, "newPassword", next));
    }

    /** Creates a user in the admin's organization with the roles; returns the ID. */
    private static String user(String name, String... roleIds) throws Exception {
        String id = id(ok(call(app, "POST", USERS, admin,
                Map.of("username", name, "email", name + "@example.com", "password", PASSWORD)), 201));
        if (roleIds.length > 0) {
            ok(call(app, "PUT", USERS + "/" + id + "/roles", admin, Map.of("roleIds", List.of(roleIds))));
        }
        return id;
    }

    private static long minutesLocked(String id) {
        Instant until = jdbc.sql("select locked_until from users where id = cast(:id as uuid)").param("id", id)
                .query(Instant.class).single();
        return Duration.between(Instant.now(), until).toMinutes();
    }

    private static void expireLock(String id) {
        jdbc.sql("update users set locked_until = now() - interval '1 second' where id = cast(:id as uuid)")
                .param("id", id).update();
    }

    private static List<String> auditActions() {
        return jdbc.sql("select action from audit_events order by created_at").query(String.class).list();
    }

    /** The per-address count lives in memory; tests share one address, so each starts afresh. */
    private static void forgetAddresses() throws Exception {
        Object throttle = app.getBean(Class.forName("com.medusa.core.authentication.service.AddressThrottle"));
        Field failures = throttle.getClass().getDeclaredField("failures");
        failures.setAccessible(true);
        synchronized (throttle) {
            ((Map<?, ?>) failures.get(throttle)).clear();
        }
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
