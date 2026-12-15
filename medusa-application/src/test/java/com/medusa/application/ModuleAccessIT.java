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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.medusa.core.common.exception.ApiException;
import com.medusa.testmodules.GuardedModule;
import com.medusa.testmodules.TestModules;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Checks that activation and permissions are enforced separately. Skipped without Docker. */
@Testcontainers(disabledWithoutDocker = true)
class ModuleAccessIT {

    private static final String ITEMS = "/api/v1/guarded/items";
    private static final String NAVIGATION = "/api/v1/platform/navigation";

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18.7");

    private static ConfigurableApplicationContext app;
    private static String admin;
    private static String reader;

    @BeforeAll
    static void startWithAUserWhoMayOnlyRead() throws Exception {
        app = TestInstance.startDevelopment(POSTGRES, "acme", GuardedModule.class, TestModules.All.class);
        admin = token(app);
        String id = json(call(app, "POST", "/api/v1/platform/users", admin,
                Map.of("username", "reader", "email", "reader@example.com", "password", PASSWORD)))
                .get("id").asString();
        assertThat(call(app, "PUT", "/api/v1/platform/users/" + id + "/roles", admin,
                Map.of("roleIds", List.of(createRole(app, "reader", "guarded.item.read")))).statusCode())
                .isEqualTo(200);
        reader = token(app, "reader");
    }

    @AfterAll
    static void stop() {
        if (app != null) {
            app.close();
        }
    }

    @Test
    void activeModuleStillChecksPermissions() throws Exception {
        change("activate");

        assertThat(get(app, ITEMS, admin).statusCode()).isEqualTo(200);
        assertThat(call(app, "POST", ITEMS, admin, null).statusCode()).isEqualTo(200);
        assertThat(get(app, ITEMS, reader).statusCode()).isEqualTo(200);
        assertProblem(call(app, "POST", ITEMS, reader, null), 403, "ACCESS_DENIED");
    }

    @Test
    void inactiveModuleRejectsReadsAndWritesEvenWithPermission() throws Exception {
        change("activate");
        change("deactivate");

        assertProblem(get(app, ITEMS, admin), 403, "MODULE_INACTIVE");
        assertProblem(call(app, "POST", ITEMS, admin, null), 403, "MODULE_INACTIVE");
        assertProblem(send(request(app, ITEMS).GET()), 401, "UNAUTHENTICATED");
    }

    @Test
    void annotationProtectsOtherBeansToo() throws Exception {
        GuardedModule.ItemService service = app.getBean(GuardedModule.ItemService.class);

        change("deactivate");
        assertThatThrownBy(service::protectedCall).isInstanceOf(ApiException.class).hasMessageContaining("not active");
        assertThat(service.openCall()).isEqualTo("done");

        change("activate");
        assertThat(service.protectedCall()).isEqualTo("done");
    }

    @Test
    void navigationShowsOnlyActiveModulesAndPermittedEntries() throws Exception {
        change("activate");
        assertThat(routes(admin)).containsExactly("guarded.items", "guarded.new-item");
        assertThat(routes(reader)).containsExactly("guarded.items");

        change("deactivate");
        assertThat(routes(admin)).isEmpty();
        assertProblem(send(request(app, NAVIGATION).GET()), 401, "UNAUTHENTICATED");
    }

    private static void change(String operation) throws Exception {
        assertThat(call(app, "POST", "/api/v1/platform/modules/" + GuardedModule.ID + "/" + operation, admin, null)
                .statusCode()).isEqualTo(200);
    }

    private static List<String> routes(String token) throws Exception {
        return json(get(app, NAVIGATION, token)).valueStream()
                .map(item -> item.get("routeKey").asString()).toList();
    }
}
