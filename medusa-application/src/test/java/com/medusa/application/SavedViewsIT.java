package com.medusa.application;

import static com.medusa.application.TestApi.PASSWORD;
import static com.medusa.application.TestApi.assertProblem;
import static com.medusa.application.TestApi.call;
import static com.medusa.application.TestApi.get;
import static com.medusa.application.TestApi.json;
import static com.medusa.application.TestApi.token;
import static com.medusa.application.TestInstance.createRole;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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

/** Saved views of lists: personal, shared, and never across organizations (decision 33). */
@Testcontainers(disabledWithoutDocker = true)
class SavedViewsIT {

    private static final String VIEWS = "/api/v1/platform/saved-views";
    private static final String LIST = "inventory.products";
    private static final Map<String, Object> SETTINGS = Map.of("status", "active", "sort", "name",
            "direction", "desc", "columns", List.of("code", "name", "custom:colour"), "page", 0, "wide", true);

    @Container
    static final PostgreSQLContainer POSTGRES = TestInstance.postgres();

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
    void clean() {
        jdbc.sql("truncate saved_views, audit_events").update();
    }

    @Test
    void personalViewsAreSeenOnlyByTheirOwnerAndSharedOnesByEveryone() throws Exception {
        String sam = user(null);
        String kim = user(null);
        JsonNode mine = ok(create(sam, "Active by name", false, SETTINGS), 201);
        assertThat(mine.get("mine").asBoolean()).isTrue();
        assertThat(mine.get("editable").asBoolean()).isTrue();
        assertThat(mine.get("settings").toString())
                .contains("\"columns\":[\"code\",\"name\",\"custom:colour\"]", "\"wide\":true", "\"page\":0");
        ok(create(admin, "Everything", true, Map.of()), 201);

        assertThat(names(sam)).containsExactly("Everything", "Active by name");
        assertThat(names(kim)).containsExactly("Everything");
        JsonNode shared = json(get(app, VIEWS + "?list=" + LIST, kim)).get(0);
        assertThat(shared.get("shared").asBoolean()).isTrue();
        assertThat(shared.get("mine").asBoolean()).isFalse();
        assertThat(shared.get("editable").asBoolean()).isFalse();
        assertThat(shared.get("ownerName").asString()).isEqualTo("admin");
        assertThat(names(kim, "inventory.stock")).isEmpty();

        // Another person's personal view does not exist for them; a shared one is not theirs to change.
        String id = mine.get("id").asString();
        assertProblem(call(app, "PUT", VIEWS + "/" + id, kim, view("Mine now", false, Map.of())), 404, "NOT_FOUND");
        assertProblem(call(app, "DELETE", VIEWS + "/" + id, kim, null), 404, "NOT_FOUND");
        assertProblem(call(app, "DELETE", VIEWS + "/" + shared.get("id").asString(), kim, null), 403, "ACCESS_DENIED");
        assertProblem(create(kim, "Public", true, Map.of()), 403, "ACCESS_DENIED");
        assertProblem(call(app, "PUT", VIEWS + "/" + id, sam, view("Active by name", true, SETTINGS)), 403,
                "ACCESS_DENIED");

        JsonNode renamed = ok(call(app, "PUT", VIEWS + "/" + id, sam,
                view(" Active, newest first ", false, Map.of("sort", "createdAt"))), 200);
        assertThat(renamed.get("name").asString()).isEqualTo("Active, newest first");
        assertThat(renamed.get("settings").toString()).isEqualTo("{\"sort\":\"createdAt\"}");
        assertThat(call(app, "DELETE", VIEWS + "/" + id, sam, null).statusCode()).isEqualTo(204);
        assertThat(names(sam)).containsExactly("Everything");
    }

    @Test
    void sharingNeedsItsPermissionAndIsAudited() throws Exception {
        String sharer = user(null, "platform.view.share");
        String sam = user(null);
        JsonNode view = ok(create(sharer, "Low stock", false, Map.of("status", "active")), 201);
        String id = view.get("id").asString();
        JsonNode shared = ok(call(app, "PUT", VIEWS + "/" + id, sharer, view("Low stock", true, Map.of())), 200);
        assertThat(shared.get("shared").asBoolean()).isTrue();
        assertThat(names(sam)).containsExactly("Low stock");
        // Another sharer may look after it, and the admin may delete it.
        ok(call(app, "PUT", VIEWS + "/" + id, admin, view("Low stock items", true, Map.of())), 200);
        ok(call(app, "PUT", VIEWS + "/" + id, admin, view("Low stock items", false, Map.of())), 200);
        // Unsharing gives it back to its owner alone; the admin no longer sees it.
        assertThat(names(sam)).isEmpty();
        assertThat(names(sharer)).containsExactly("Low stock items");
        assertProblem(call(app, "DELETE", VIEWS + "/" + id, admin, null), 404, "NOT_FOUND");
        assertThat(jdbc.sql("select action from audit_events where action like 'platform.saved-view.%' order by created_at")
                .query(String.class).list()).containsExactly("platform.saved-view.shared",
                "platform.saved-view.changed", "platform.saved-view.unshared");
    }

    @Test
    void settingsAndNamesAreChecked() throws Exception {
        String sam = user(null);
        assertProblem(create(sam, " ", false, Map.of()), 422, "INVALID_VIEW");
        assertProblem(create(sam, "x".repeat(101), false, Map.of()), 422, "INVALID_VIEW");
        assertProblem(call(app, "POST", VIEWS, sam, Map.of("list", "Products", "view", view("A", false, Map.of()))),
                422, "INVALID_VIEW");
        assertProblem(create(sam, "A", false, Map.of("bad key", "x")), 422, "INVALID_VIEW");
        assertProblem(create(sam, "A", false, Map.of("search", "x".repeat(201))), 422, "INVALID_VIEW");
        assertProblem(create(sam, "A", false, Map.of("filter", Map.of("nested", true))), 422, "INVALID_VIEW");
        assertProblem(create(sam, "A", false, Map.of("columns", List.of(1, 2))), 422, "INVALID_VIEW");
        Map<String, Object> many = new java.util.HashMap<>();
        for (int i = 0; i < 21; i++) {
            many.put("s" + i, i);
        }
        assertProblem(create(sam, "A", false, many), 422, "INVALID_VIEW");

        ok(create(sam, "Mine", false, Map.of()), 201);
        assertProblem(create(sam, "MINE", false, Map.of()), 409, "VIEW_NAME_TAKEN");
        // A personal and a shared view may have the same name, and so may two people's views.
        ok(create(admin, "Mine", true, Map.of()), 201);
        ok(create(user(null), "Mine", false, Map.of()), 201);
        assertProblem(create(admin, "mine", true, Map.of()), 409, "VIEW_NAME_TAKEN");
        for (int i = 1; i < SavedViewLimits.PERSONAL; i++) {
            ok(create(sam, "View " + i, false, Map.of()), 201);
        }
        assertProblem(create(sam, "One too many", false, Map.of()), 422, "TOO_MANY_VIEWS");
    }

    @Test
    void viewsStayInTheirOrganization() throws Exception {
        ok(create(admin, "Everything", true, Map.of()), 201);
        UUID other = UUID.randomUUID();
        jdbc.sql("insert into organizations values (:id, :code, 'Other', true, now(), now())")
                .param("id", other).param("code", "other-" + other.toString().substring(0, 8)).update();
        String stranger = user(other, "platform.view.share");
        assertThat(names(stranger)).isEmpty();
        String id = json(get(app, VIEWS + "?list=" + LIST, admin)).get(0).get("id").asString();
        assertProblem(call(app, "DELETE", VIEWS + "/" + id, stranger, null), 404, "NOT_FOUND");
        ok(create(stranger, "Everything", true, Map.of()), 201);
    }

    @Test
    void twoViewsWithOneNameAtOnceGiveOne() throws Exception {
        String sam = user(null);
        List<Callable<HttpResponse<String>>> requests = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            requests.add(() -> create(sam, "Same", false, Map.of()));
        }
        List<Integer> statuses = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(requests.size())) {
            for (Future<HttpResponse<String>> answer : pool.invokeAll(requests)) {
                statuses.add(answer.get().statusCode());
            }
        }
        assertThat(statuses.stream().sorted()).containsExactly(201, 409, 409, 409, 409, 409);
    }

    private static HttpResponse<String> create(String token, String name, boolean shared, Map<String, Object> settings)
            throws Exception {
        return call(app, "POST", VIEWS, token, Map.of("list", LIST, "view", view(name, shared, settings)));
    }

    private static Map<String, Object> view(String name, boolean shared, Map<String, Object> settings) {
        return Map.of("name", name, "shared", shared, "settings", settings);
    }

    private static List<String> names(String token) throws Exception {
        return names(token, LIST);
    }

    private static List<String> names(String token, String list) throws Exception {
        return json(get(app, VIEWS + "?list=" + list, token)).valueStream()
                .map(view -> view.get("name").asString()).toList();
    }

    private static JsonNode ok(HttpResponse<String> response, int status) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        return json(response);
    }

    private static String user(UUID organizationId, String... permissions) throws Exception {
        String name = "user-" + UUID.randomUUID().toString().substring(0, 8);
        String id = ok(call(app, "POST", "/api/v1/platform/users", admin,
                Map.of("username", name, "email", name + "@example.com", "password", PASSWORD)), 201)
                .get("id").asString();
        List<Object> roles = new ArrayList<>();
        for (String key : permissions) {
            roles.add(createRole(app, name + "-" + key, key));
        }
        assertThat(call(app, "PUT", "/api/v1/platform/users/" + id + "/roles", admin, Map.of("roleIds", roles))
                .statusCode()).isEqualTo(200);
        if (organizationId != null) {
            jdbc.sql("update user_organizations set organization_id = :organization where user_id = :user")
                    .param("organization", organizationId).param("user", UUID.fromString(id)).update();
        }
        return token(app, name);
    }

    /** As in SavedViewService. */
    private static final class SavedViewLimits {
        static final int PERSONAL = 50;
    }
}
