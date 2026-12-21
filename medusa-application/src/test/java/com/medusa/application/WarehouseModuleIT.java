package com.medusa.application;

import static com.medusa.application.TestApi.PASSWORD;
import static com.medusa.application.TestApi.assertProblem;
import static com.medusa.application.TestApi.call;
import static com.medusa.application.TestApi.get;
import static com.medusa.application.TestApi.json;
import static com.medusa.application.TestApi.send;
import static com.medusa.application.TestApi.token;
import static com.medusa.application.TestInstance.createRole;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.medusa.modules.warehouse.api.WarehouseLookup;
import com.medusa.modules.warehouse.api.WarehouseNotUsableException;
import com.medusa.modules.warehouse.api.WarehouseSummary;
import java.net.http.HttpResponse;
import java.util.Arrays;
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

/** The Warehouse module, through its API and through the lookup other modules use. */
@Testcontainers(disabledWithoutDocker = true)
class WarehouseModuleIT {

    private static final String WAREHOUSES = "/api/v1/warehouse/warehouses";
    private static final String MODULE = "/api/v1/platform/modules/medusa-warehouse";

    @Container
    static final PostgreSQLContainer POSTGRES = TestInstance.postgres();

    private static ConfigurableApplicationContext app;
    private static JdbcClient jdbc;
    private static WarehouseLookup lookup;
    private static String admin;
    private static UUID organization;

    @BeforeAll
    static void start() throws Exception {
        app = TestInstance.startDevelopment(POSTGRES, "acme");
        jdbc = app.getBean(JdbcClient.class);
        lookup = app.getBean(WarehouseLookup.class);
        admin = token(app);
        organization = jdbc.sql("select organization_id from user_organizations").query(UUID.class).list().getFirst();
    }

    @AfterAll
    static void stop() {
        if (app != null) {
            app.close();
        }
    }

    @BeforeEach
    void activateWithoutData() throws Exception {
        jdbc.sql("delete from warehouse_warehouses").update();
        jdbc.sql("delete from audit_events").update();
        assertThat(call(app, "POST", MODULE + "/activate", admin, null).statusCode()).isEqualTo(200);
    }

    @Test
    void warehousesAreCreatedReadAndUpdated() throws Exception {
        HttpResponse<String> response = call(app, "POST", WAREHOUSES, admin,
                Map.of("code", " main-1 ", "name", " Main warehouse ", "description", "Ground floor"));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        JsonNode created = json(response);
        String id = created.get("id").asString();
        assertThat(created.get("code").asString()).isEqualTo("MAIN-1");
        assertThat(created.get("name").asString()).isEqualTo("Main warehouse");
        assertThat(created.get("active").asBoolean()).isTrue();
        assertThat(created.get("createdAt").isNull()).isFalse();
        assertThat(json(get(app, WAREHOUSES + "/" + id, admin))).isEqualTo(created);

        JsonNode updated = json(call(app, "PUT", WAREHOUSES + "/" + id, admin,
                Map.of("name", "Main", "description", " ")));
        assertThat(updated.get("code").asString()).isEqualTo("MAIN-1");
        assertThat(updated.get("name").asString()).isEqualTo("Main");
        assertThat(updated.get("description").isNull()).isTrue();
        assertThat(json(get(app, WAREHOUSES + "/" + id, admin))).isEqualTo(updated);

        assertThat(audit()).containsExactly("warehouse.created warehouse:" + id, "warehouse.updated warehouse:" + id);
    }

    @Test
    void codesAreUniquePerOrganizationIgnoringCase() throws Exception {
        create("MAIN", "Main");
        assertProblem(call(app, "POST", WAREHOUSES, admin, Map.of("code", "main", "name", "Again")), 409, "CONFLICT");
        assertThat(names(json(get(app, WAREHOUSES, admin)))).containsExactly("Main");
    }

    @Test
    void invalidRequestsAreRejected() throws Exception {
        for (String code : List.of(" ", "-A", "WITH SPACE", "A".repeat(21), "ÄB")) {
            assertProblem(call(app, "POST", WAREHOUSES, admin, Map.of("code", code, "name", "X")),
                    400, "VALIDATION_FAILED");
        }
        assertProblem(call(app, "POST", WAREHOUSES, admin, Map.of("code", "A", "name", " ")), 400, "VALIDATION_FAILED");
        assertProblem(get(app, WAREHOUSES + "?size=101", admin), 400, "BAD_REQUEST");
        assertProblem(get(app, WAREHOUSES + "?sort=organizationId", admin), 400, "BAD_REQUEST");
        assertProblem(get(app, WAREHOUSES + "/" + UUID.randomUUID(), admin), 404, "NOT_FOUND");
    }

    @Test
    void listCanBeSearchedFilteredSortedAndPaged() throws Exception {
        create("B-2", "Berlin");
        create("A-1", "Amsterdam");
        String closed = create("C_3", "Cologne 100%");
        call(app, "POST", WAREHOUSES + "/" + closed + "/deactivate", admin, null);

        assertThat(names(json(get(app, WAREHOUSES, admin)))).containsExactly("Amsterdam", "Berlin", "Cologne 100%");
        assertThat(names(json(get(app, WAREHOUSES + "?sort=name&direction=desc", admin))))
                .containsExactly("Cologne 100%", "Berlin", "Amsterdam");
        assertThat(names(json(get(app, WAREHOUSES + "?search=b-", admin)))).containsExactly("Berlin");
        assertThat(names(json(get(app, WAREHOUSES + "?search=AMSTER", admin)))).containsExactly("Amsterdam");
        assertThat(names(json(get(app, WAREHOUSES + "?search=%25", admin)))).containsExactly("Cologne 100%");
        assertThat(names(json(get(app, WAREHOUSES + "?search=_", admin)))).containsExactly("Cologne 100%");
        assertThat(names(json(get(app, WAREHOUSES + "?active=true", admin)))).containsExactly("Amsterdam", "Berlin");
        assertThat(names(json(get(app, WAREHOUSES + "?active=false", admin)))).containsExactly("Cologne 100%");

        JsonNode page = json(get(app, WAREHOUSES + "?size=2&page=1", admin));
        assertThat(names(page)).containsExactly("Cologne 100%");
        assertThat(page.get("totalItems").asInt()).isEqualTo(3);
    }

    @Test
    void warehousesAreActivatedAndDeactivatedOnce() throws Exception {
        String id = create("MAIN", "Main");
        for (int time = 0; time < 2; time++) {
            assertThat(json(call(app, "POST", WAREHOUSES + "/" + id + "/deactivate", admin, null))
                    .get("active").asBoolean()).isFalse();
        }
        assertThat(json(call(app, "POST", WAREHOUSES + "/" + id + "/activate", admin, null))
                .get("active").asBoolean()).isTrue();
        assertThat(audit()).containsExactly("warehouse.created warehouse:" + id,
                "warehouse.deactivated warehouse:" + id, "warehouse.activated warehouse:" + id);
    }

    @Test
    void readingAndManagingNeedSeparatePermissions() throws Exception {
        String reader = createUser("reader", "warehouse.warehouse.read");
        String outsider = createUser("outsider", "platform.user.read");
        String id = create("MAIN", "Main");

        assertThat(get(app, WAREHOUSES, reader).statusCode()).isEqualTo(200);
        assertThat(get(app, WAREHOUSES + "/" + id, reader).statusCode()).isEqualTo(200);
        assertProblem(call(app, "POST", WAREHOUSES, reader, Map.of("code", "NEW", "name", "New")), 403, "ACCESS_DENIED");
        assertProblem(call(app, "PUT", WAREHOUSES + "/" + id, reader, Map.of("name", "X")), 403, "ACCESS_DENIED");
        assertProblem(call(app, "POST", WAREHOUSES + "/" + id + "/deactivate", reader, null), 403, "ACCESS_DENIED");
        assertProblem(get(app, WAREHOUSES, outsider), 403, "ACCESS_DENIED");
        assertThat(navigation(reader)).containsExactly("warehouse.warehouses");
        assertThat(navigation(outsider)).isEmpty();
        assertProblem(send(TestApi.request(app, WAREHOUSES).GET()), 401, "UNAUTHENTICATED");
    }

    @Test
    void organizationsCannotSeeOrChangeEachOthersWarehouses() throws Exception {
        UUID other = otherOrganization();
        String stranger = createUser("stranger", other, "warehouse.warehouse.read", "warehouse.warehouse.manage");
        String id = create("MAIN", "Main");

        HttpResponse<String> list = get(app, WAREHOUSES, stranger);
        assertThat(list.statusCode()).as(list.body()).isEqualTo(200);
        assertThat(json(list).get("totalItems").asInt()).isZero();
        assertProblem(get(app, WAREHOUSES + "/" + id, stranger), 404, "NOT_FOUND");
        assertProblem(call(app, "PUT", WAREHOUSES + "/" + id, stranger, Map.of("name", "Taken")), 404, "NOT_FOUND");
        assertProblem(call(app, "POST", WAREHOUSES + "/" + id + "/deactivate", stranger, null), 404, "NOT_FOUND");

        HttpResponse<String> sameCode = call(app, "POST", WAREHOUSES, stranger, Map.of("code", "main", "name", "Theirs"));
        assertThat(sameCode.statusCode()).as(sameCode.body()).isEqualTo(201);
        assertThat(names(json(get(app, WAREHOUSES, admin)))).containsExactly("Main");
    }

    @Test
    void deactivatingTheModuleBlocksEveryEndpointAndKeepsTheWarehouses() throws Exception {
        String id = create("MAIN", "Main");
        assertThat(call(app, "POST", MODULE + "/deactivate", admin, null).statusCode()).isEqualTo(200);
        assertProblem(get(app, WAREHOUSES, admin), 403, "MODULE_INACTIVE");
        assertProblem(get(app, WAREHOUSES + "/" + id, admin), 403, "MODULE_INACTIVE");
        assertProblem(call(app, "POST", WAREHOUSES, admin, Map.of("code", "NEW", "name", "New")), 403, "MODULE_INACTIVE");
        assertProblem(call(app, "PUT", WAREHOUSES + "/" + id, admin, Map.of("name", "X")), 403, "MODULE_INACTIVE");
        assertProblem(call(app, "POST", WAREHOUSES + "/" + id + "/deactivate", admin, null), 403, "MODULE_INACTIVE");
        assertThat(navigation(admin)).doesNotContain("warehouse.warehouses");

        assertThat(call(app, "POST", MODULE + "/activate", admin, null).statusCode()).isEqualTo(200);
        assertThat(names(json(get(app, WAREHOUSES, admin)))).containsExactly("Main");
    }

    @Test
    void theLookupRejectsOtherOrganizationsAndInactiveWarehouses() throws Exception {
        UUID id = UUID.fromString(create("MAIN", "Main"));
        UUID other = otherOrganization();

        assertThat(lookup.requireActive(organization, id)).isEqualTo(new WarehouseSummary(id, "MAIN", "Main", true));
        assertThat(lookup.find(other, id)).isEmpty();
        assertThat(lookup.find(organization, UUID.randomUUID())).isEmpty();
        assertThat(lookup.find(organization, null)).isEmpty();
        assertNotUsable(other, id, WarehouseNotUsableException.Reason.NOT_FOUND);
        assertNotUsable(organization, UUID.randomUUID(), WarehouseNotUsableException.Reason.NOT_FOUND);

        call(app, "POST", WAREHOUSES + "/" + id + "/deactivate", admin, null);
        assertThat(lookup.find(organization, id)).contains(new WarehouseSummary(id, "MAIN", "Main", false));
        assertNotUsable(organization, id, WarehouseNotUsableException.Reason.INACTIVE);
    }

    private static void assertNotUsable(UUID organizationId, UUID warehouseId, WarehouseNotUsableException.Reason reason) {
        assertThatThrownBy(() -> lookup.requireActive(organizationId, warehouseId))
                .isInstanceOfSatisfying(WarehouseNotUsableException.class, exception -> {
                    assertThat(exception.reason()).isEqualTo(reason);
                    assertThat(exception.warehouseId()).isEqualTo(warehouseId);
                });
    }

    private static String create(String code, String name) throws Exception {
        HttpResponse<String> response = call(app, "POST", WAREHOUSES, admin, Map.of("code", code, "name", name));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        return json(response).get("id").asString();
    }

    private static List<String> names(JsonNode page) {
        return page.get("items").valueStream().map(item -> item.get("name").asString()).toList();
    }

    private static List<String> audit() {
        return jdbc.sql("select action || ' ' || target from audit_events where action like 'warehouse.%' order by created_at, id")
                .query(String.class).list();
    }

    private static List<String> navigation(String token) throws Exception {
        return json(get(app, "/api/v1/platform/navigation", token)).valueStream()
                .map(entry -> entry.get("routeKey").asString()).toList();
    }

    private static UUID otherOrganization() {
        UUID other = UUID.randomUUID();
        jdbc.sql("insert into organizations values (:id, :code, 'Other', true, now(), now())")
                .param("id", other).param("code", "other-" + other.toString().substring(0, 8)).update();
        return other;
    }

    private static String createUser(String username, String permission) throws Exception {
        return createUser(username, null, permission);
    }

    /** @param organizationId null for the administrator's organization */
    private static String createUser(String username, UUID organizationId, String... permissions) throws Exception {
        String name = username + "-" + UUID.randomUUID().toString().substring(0, 8);
        String id = json(call(app, "POST", "/api/v1/platform/users", admin,
                Map.of("username", name, "email", name + "@example.com", "password", PASSWORD)))
                .get("id").asString();
        assertThat(call(app, "PUT", "/api/v1/platform/users/" + id + "/roles", admin,
                Map.of("roleIds", Arrays.stream(permissions).map(key -> createRole(app, name + "-" + key, key)).toList()))
                .statusCode()).isEqualTo(200);
        if (organizationId != null) {
            jdbc.sql("update user_organizations set organization_id = :organization where user_id = :user")
                    .param("organization", organizationId).param("user", UUID.fromString(id)).update();
        }
        return token(app, name);
    }
}
