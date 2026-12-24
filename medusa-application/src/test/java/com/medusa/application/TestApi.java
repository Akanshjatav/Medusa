package com.medusa.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import org.springframework.context.ConfigurableApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** HTTP calls to a running test instance. */
final class TestApi {

    static final String PASSWORD = "correct-password";

    private static final String LOGIN = "/api/v1/auth/login";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    private TestApi() {
    }

    static HttpResponse<String> login(ConfigurableApplicationContext instance, String username, String password)
            throws IOException, InterruptedException {
        return send(request(instance, LOGIN)
                .header("Content-Type", "application/json")
                .POST(loginBody(username, password)));
    }

    static HttpRequest.BodyPublisher loginBody(String username, String password) {
        return HttpRequest.BodyPublishers.ofString(
                JSON.writeValueAsString(Map.of("username", username, "password", password)));
    }

    /** Access token of the development administrator. */
    static String token(ConfigurableApplicationContext instance) throws IOException, InterruptedException {
        return token(instance, "admin");
    }

    /**
     * Logs in with the shared test password. A user an administrator just made must choose their own
     * password first; this does it twice, ending on the shared password again, so tests can log in
     * the same way later.
     */
    static String token(ConfigurableApplicationContext instance, String username)
            throws IOException, InterruptedException {
        HttpResponse<String> response = login(instance, username, PASSWORD);
        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode login = json(response);
        String token = login.get("accessToken").asString();
        if (login.get("passwordChangeRequired").asBoolean()) {
            String between = PASSWORD + "-chosen";
            token = changePassword(instance, token, PASSWORD, between);
            token = changePassword(instance, token, between, PASSWORD);
        }
        return token;
    }

    private static String changePassword(ConfigurableApplicationContext instance, String token, String from,
            String to) throws IOException, InterruptedException {
        HttpResponse<String> response = call(instance, "POST", "/api/v1/auth/password", token,
                Map.of("currentPassword", from, "newPassword", to));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return json(response).get("accessToken").asString();
    }

    static HttpResponse<String> get(ConfigurableApplicationContext instance, String path, String token)
            throws IOException, InterruptedException {
        return call(instance, "GET", path, token, null);
    }

    /** Sends {@code body} as JSON, or no body when it is null. */
    static HttpResponse<String> call(
            ConfigurableApplicationContext instance, String method, String path, String token, Object body)
            throws IOException, InterruptedException {
        return send(request(instance, path)
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .method(method, body == null
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body))));
    }

    /** Asks Inventory to reverse a whole stock document, under a new key. */
    static HttpResponse<String> reverseStock(ConfigurableApplicationContext instance, String token, String documentId)
            throws IOException, InterruptedException {
        return send(request(instance, "/api/v1/inventory/stock-documents/" + documentId + "/reverse")
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", java.util.UUID.randomUUID().toString())
                .POST(HttpRequest.BodyPublishers.ofString("{\"note\":\"Wrong goods\"}")));
    }

    static HttpRequest.Builder request(ConfigurableApplicationContext instance, String path) {
        String port = instance.getEnvironment().getRequiredProperty("local.server.port");
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
    }

    static HttpResponse<String> send(HttpRequest.Builder request) throws IOException, InterruptedException {
        return HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    static JsonNode json(HttpResponse<String> response) {
        return JSON.readTree(response.body());
    }

    static void assertProblem(HttpResponse<String> response, int status, String code) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        assertThat(response.headers().firstValue("Content-Type").orElse("")).startsWith("application/problem+json");
        JsonNode body = json(response);
        assertThat(body.get("code").asString()).isEqualTo(code);
        assertThat(body.get("correlationId").asString())
                .isEqualTo(response.headers().firstValue("X-Correlation-ID").orElseThrow());
    }
}
