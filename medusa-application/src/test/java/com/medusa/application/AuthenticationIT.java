package com.medusa.application;

import static com.medusa.application.TestApi.PASSWORD;
import static com.medusa.application.TestApi.assertProblem;
import static com.medusa.application.TestApi.get;
import static com.medusa.application.TestApi.json;
import static com.medusa.application.TestApi.login;
import static com.medusa.application.TestApi.loginBody;
import static com.medusa.application.TestApi.request;
import static com.medusa.application.TestApi.send;
import static com.medusa.application.TestApi.token;
import static com.medusa.application.TestInstance.startDevelopment;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest;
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

/** Exercises login over HTTP. Needs Docker; reported as skipped when Docker is not available. */
@Testcontainers(disabledWithoutDocker = true)
class AuthenticationIT {

    private static final String LOGIN = "/api/v1/auth/login";
    private static final String ME = "/api/v1/auth/me";

    @Container
    static final PostgreSQLContainer POSTGRES = TestInstance.postgres();

    private static ConfigurableApplicationContext acme;
    private static JdbcClient jdbc;

    @BeforeAll
    static void startInstance() {
        acme = startDevelopment(POSTGRES, "acme");
        jdbc = acme.getBean(JdbcClient.class);
    }

    @AfterAll
    static void stopInstance() {
        if (acme != null) {
            acme.close();
        }
    }

    @BeforeEach
    void resetState() {
        jdbc.sql("update users set active = true").update();
        jdbc.sql("update organizations set active = true").update();
        jdbc.sql("delete from audit_events").update();
    }

    @Test
    void loginReturnsATokenThatIdentifiesTheUser() throws Exception {
        HttpResponse<String> login = login(acme, "Admin", PASSWORD);
        assertThat(login.statusCode()).isEqualTo(200);
        assertThat(json(login).get("tokenType").asString()).isEqualTo("Bearer");

        HttpResponse<String> me = get(acme, ME, json(login).get("accessToken").asString());
        assertThat(me.statusCode()).isEqualTo(200);
        JsonNode body = json(me);
        assertThat(body.get("username").asString()).isEqualTo("admin");
        assertThat(body.get("organization").get("code").asString()).isEqualTo("default");
        assertThat(body.get("roles").get(0).asString()).isEqualTo("platform-administrator");
        assertThat(body.get("permissions").toString()).contains("platform.user.read");
        // Only the flag and the reset permission name the password: no password and no hash.
        assertThat(me.body().replace("passwordChangeRequired", "").replace("reset-password", "")).doesNotContainIgnoringCase("password").doesNotContain("$2");
    }

    @Test
    void failedLoginsLookTheSameAndTheAuditHoldsTheReason() throws Exception {
        HttpResponse<String> wrongPassword = login(acme, "admin", "wrong-password");
        HttpResponse<String> unknownUser = login(acme, "secret-typed-here", "wrong-password");
        jdbc.sql("update users set active = false").update();
        HttpResponse<String> inactive = login(acme, "admin", PASSWORD);
        jdbc.sql("update users set active = true").update();
        jdbc.sql("update organizations set active = false").update();
        HttpResponse<String> noOrganization = login(acme, "admin", PASSWORD);

        for (HttpResponse<String> response : List.of(wrongPassword, unknownUser, inactive, noOrganization)) {
            assertProblem(response, 401, "INVALID_CREDENTIALS");
            assertThat(json(response).get("detail").asString())
                    .isEqualTo("The username or password is incorrect.");
        }
        assertThat(jdbc.sql("select detail from audit_events order by created_at, id").query(String.class).list())
                .containsExactly("wrong password", "unknown username", "user is inactive", "no active organization");
        assertThat(jdbc.sql("select audit_events::text from audit_events").query(String.class).list())
                .noneMatch(row -> row.contains("secret-typed-here") || row.contains("wrong-password"));
    }

    @Test
    void successfulLoginIsAuditedWithInstanceActorOrganizationAndCorrelationId() throws Exception {
        HttpResponse<String> response = send(request(acme, LOGIN)
                .header("Content-Type", "application/json")
                .header("X-Correlation-ID", "test-correlation-1")
                .POST(loginBody("admin", PASSWORD)));
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("X-Correlation-ID")).contains("test-correlation-1");

        Map<String, Object> event = jdbc.sql("select * from audit_events").query().singleRow();
        Object adminId = jdbc.sql("select id from users where username = 'admin'").query().singleValue();
        Object organizationId = jdbc.sql("select id from organizations").query().singleValue();
        assertThat(event)
                .containsEntry("action", "auth.login.succeeded")
                .containsEntry("instance_id", "acme")
                .containsEntry("actor_id", adminId)
                .containsEntry("organization_id", organizationId)
                .containsEntry("target", "user:" + adminId)
                .containsEntry("correlation_id", "test-correlation-1");
    }

    @Test
    void deactivatedUserIsRejectedBeforeTheTokenExpires() throws Exception {
        String token = token(acme);
        assertThat(get(acme, ME, token).statusCode()).isEqualTo(200);

        jdbc.sql("update users set active = false").update();

        assertProblem(get(acme, ME, token), 401, "UNAUTHENTICATED");
    }

    @Test
    void requestsWithoutAValidTokenAreRejected() throws Exception {
        for (HttpResponse<String> response : List.of(
                send(request(acme, ME).GET()),
                get(acme, ME, "not-a-token"),
                send(request(acme, "/api/v1/unknown").GET()))) {
            assertProblem(response, 401, "UNAUTHENTICATED");
            assertThat(response.headers().firstValue("WWW-Authenticate")).contains("Bearer");
        }
    }

    @Test
    void anotherInstanceOfTheSameBuildRejectsTheTokenEvenWithTheSameKey() throws Exception {
        try (ConfigurableApplicationContext globex = startDevelopment(POSTGRES, "globex")) {
            assertThat(get(globex, ME, token(globex)).statusCode()).isEqualTo(200);
            assertProblem(get(globex, ME, token(acme)), 401, "UNAUTHENTICATED");
            assertProblem(get(acme, ME, token(globex)), 401, "UNAUTHENTICATED");
        }
    }

    @Test
    void publishesOnlyThePublicKey() throws Exception {
        HttpResponse<String> response = send(request(acme, "/.well-known/jwks.json").GET());
        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode key = json(response).get("keys").get(0);
        assertThat(key.propertyNames()).containsExactlyInAnyOrder("kty", "e", "use", "kid", "alg", "n");
    }

    @Test
    void invalidRequestsUseTheSameErrorFormat() throws Exception {
        HttpResponse<String> blank = login(acme, "", PASSWORD);
        assertProblem(blank, 400, "VALIDATION_FAILED");
        assertThat(json(blank).get("errors").get(0).get("field").asString()).isEqualTo("username");
        assertThat(blank.body()).doesNotContain(PASSWORD);

        assertProblem(send(request(acme, LOGIN)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{"))), 400, "BAD_REQUEST");
        assertProblem(get(acme, "/api/v1/unknown", token(acme)), 404, "NOT_FOUND");
    }

    @Test
    void logoutReturnsNoContent() throws Exception {
        assertThat(send(request(acme, "/api/v1/auth/logout")
                .header("Authorization", "Bearer " + token(acme))
                .POST(HttpRequest.BodyPublishers.noBody())).statusCode()).isEqualTo(204);
    }
}
