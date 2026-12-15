package com.medusa.application;

import static com.medusa.application.TestApi.PASSWORD;
import static com.medusa.application.TestApi.assertProblem;
import static com.medusa.application.TestApi.call;
import static com.medusa.application.TestApi.get;
import static com.medusa.application.TestApi.json;
import static com.medusa.application.TestApi.request;
import static com.medusa.application.TestApi.send;
import static com.medusa.application.TestApi.token;
import static com.medusa.application.TestInstance.createRole;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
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

/** The installed sample module, used through the API only. Skipped when Docker is not available. */
@Testcontainers(disabledWithoutDocker = true)
class SampleModuleIT {

    private static final String RECORDS = "/api/v1/sample/records";
    private static final String MODULE = "/api/v1/platform/modules/medusa-sample";

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18.7");

    private static ConfigurableApplicationContext app;
    private static JdbcClient jdbc;
    private static String admin;

    @BeforeAll
    static void start() throws Exception {
        app = TestInstance.startDevelopment(POSTGRES, "acme");
        jdbc = app.getBean(JdbcClient.class);
        admin = token(app);
    }

    @AfterAll
    static void stop() {
        if (app != null) {
            app.close();
        }
    }

    @BeforeEach
    void activateWithoutData() throws Exception {
        jdbc.sql("delete from sample_records").update();
        jdbc.sql("delete from module_configurations").update();
        assertThat(call(app, "POST", MODULE + "/activate", admin, null).statusCode()).isEqualTo(200);
    }

    @Test
    void recordsAreCreatedListedAndRead() throws Exception {
        HttpResponse<String> response = call(app, "POST", RECORDS, admin,
                Map.of("name", " First ", "description", "Something"));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        JsonNode created = json(response);
        assertThat(UUID.fromString(created.get("id").asString()).version()).isEqualTo(7);
        assertThat(created.get("name").asString()).isEqualTo("First");
        assertThat(created.get("createdBy").asString())
                .isEqualTo(json(get(app, "/api/v1/auth/me", admin)).get("id").asString());
        assertThat(created.get("createdAt").asString()).isNotBlank();
        create(admin, "Second");

        JsonNode page = json(get(app, RECORDS, admin));
        assertThat(names(page)).containsExactly("Second", "First");
        assertThat(page.get("items").get(0).get("description").isNull()).isTrue();
        assertThat(page.get("size").asInt()).isEqualTo(20);
        assertThat(page.get("totalItems").asInt()).isEqualTo(2);
        JsonNode detail = json(get(app, RECORDS + "/" + created.get("id").asString(), admin));
        assertThat(detail).isEqualTo(created);
    }

    @Test
    void recordsCanBeSearchedAndSorted() throws Exception {
        create(admin, "Banana");
        create(admin, "apple pie");
        create(admin, "Cherry");

        assertThat(names(json(get(app, RECORDS, admin)))).containsExactly("Cherry", "apple pie", "Banana");
        assertThat(names(json(get(app, RECORDS + "?sort=name&direction=asc", admin))))
                .containsExactly("apple pie", "Banana", "Cherry");
        JsonNode found = json(get(app, RECORDS + "?search=AN", admin));
        assertThat(names(found)).containsExactly("Banana");
        assertThat(found.get("totalItems").asInt()).isEqualTo(1);
        assertProblem(get(app, RECORDS + "?sort=organizationId", admin), 400, "BAD_REQUEST");
    }

    @Test
    void invalidRequestsAreRejected() throws Exception {
        assertProblem(call(app, "POST", RECORDS, admin, Map.of("name", " ")), 400, "VALIDATION_FAILED");
        assertProblem(call(app, "POST", RECORDS, admin, Map.of("name", "a".repeat(201))), 400, "VALIDATION_FAILED");
        assertProblem(get(app, RECORDS + "?page=-1", admin), 400, "BAD_REQUEST");
        assertProblem(get(app, RECORDS + "/" + UUID.randomUUID(), admin), 404, "NOT_FOUND");
    }

    @Test
    void deactivationBlocksEveryEndpointAndKeepsTheRecords() throws Exception {
        String id = create(admin, "Kept");
        assertThat(navigation(admin)).containsExactly("sample.records");
        assertThat(json(get(app, "/api/v1/platform/navigation", admin)).get(0).get("moduleName").asString())
                .isEqualTo("Sample");

        assertThat(call(app, "POST", MODULE + "/deactivate", admin, null).statusCode()).isEqualTo(200);
        assertThat(navigation(admin)).isEmpty();
        assertProblem(get(app, RECORDS, admin), 403, "MODULE_INACTIVE");
        assertProblem(get(app, RECORDS + "/" + id, admin), 403, "MODULE_INACTIVE");
        assertProblem(call(app, "POST", RECORDS, admin, Map.of("name", "New")), 403, "MODULE_INACTIVE");

        assertThat(call(app, "POST", MODULE + "/activate", admin, null).statusCode()).isEqualTo(200);
        assertThat(names(json(get(app, RECORDS, admin)))).containsExactly("Kept");
    }

    @Test
    void readingAndCreatingNeedSeparatePermissions() throws Exception {
        String reader = createUser("reader", "sample.record.read");
        String outsider = createUser("outsider", "platform.user.read");
        String id = create(admin, "Visible");

        assertThat(get(app, RECORDS, reader).statusCode()).isEqualTo(200);
        assertProblem(call(app, "POST", RECORDS, reader, Map.of("name", "New")), 403, "ACCESS_DENIED");
        assertProblem(get(app, RECORDS, outsider), 403, "ACCESS_DENIED");
        assertProblem(get(app, RECORDS + "/" + id, outsider), 403, "ACCESS_DENIED");
        assertThat(navigation(outsider)).isEmpty();
        assertProblem(send(request(app, RECORDS).GET()), 401, "UNAUTHENTICATED");
    }

    @Test
    void organizationsCannotSeeEachOthersRecords() throws Exception {
        String stranger = createUser("stranger", "sample.record.read");
        UUID other = UUID.randomUUID();
        jdbc.sql("insert into organizations values (:id, 'other', 'Other', true, now(), now())")
                .param("id", other).update();
        jdbc.sql("""
                update user_organizations set organization_id = :id
                where user_id = (select id from users where username = 'stranger')""")
                .param("id", other).update();
        stranger = token(app, "stranger");
        String id = create(admin, "Private");

        JsonNode page = json(get(app, RECORDS, stranger));
        assertThat(page.get("items").isEmpty()).isTrue();
        assertThat(page.get("totalItems").asInt()).isZero();
        assertProblem(get(app, RECORDS + "/" + id, stranger), 404, "NOT_FOUND");
    }

    @Test
    void settingsTakeEffectAtOnce() throws Exception {
        for (String name : List.of("One", "Two", "Three")) {
            create(admin, name);
        }
        configure("PLATFORM", "sample.records.pageSize", "1");
        configure("ORGANIZATION", "sample.records.pageSize", "2");
        assertThat(names(json(get(app, RECORDS, admin)))).containsExactly("Three", "Two");
        assertThat(names(json(get(app, RECORDS + "?page=1", admin)))).containsExactly("One");

        configure("ORGANIZATION", "sample.records.enabled", "false");
        assertProblem(call(app, "POST", RECORDS, admin, Map.of("name", "Four")), 409, "CONFLICT");
        assertThat(get(app, RECORDS, admin).statusCode()).isEqualTo(200);
    }

    private static String create(String token, String name) throws Exception {
        HttpResponse<String> response = call(app, "POST", RECORDS, token, Map.of("name", name));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        return json(response).get("id").asString();
    }

    private static void configure(String scope, String key, String value) throws Exception {
        assertThat(call(app, "PUT", "/api/v1/platform/configurations/medusa-sample", admin,
                Map.of("scope", scope, "values", new HashMap<>(Map.of(key, value)))).statusCode()).isEqualTo(200);
    }

    private static List<String> names(JsonNode page) {
        return page.get("items").valueStream().map(item -> item.get("name").asString()).toList();
    }

    private static List<String> navigation(String token) throws Exception {
        return json(get(app, "/api/v1/platform/navigation", token)).valueStream()
                .map(entry -> entry.get("routeKey").asString()).toList();
    }

    private static String createUser(String username, String permission) throws Exception {
        String id = json(call(app, "POST", "/api/v1/platform/users", admin,
                Map.of("username", username, "email", username + "@example.com", "password", PASSWORD)))
                .get("id").asString();
        assertThat(call(app, "PUT", "/api/v1/platform/users/" + id + "/roles", admin,
                Map.of("roleIds", List.of(createRole(app, username, permission)))).statusCode()).isEqualTo(200);
        return token(app, username);
    }
}
