package com.medusa.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.medusa.testmodules.TestModules;
import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Each test gets a fresh database. Skipped when Docker is not available. */
@Testcontainers(disabledWithoutDocker = true)
class ModuleMigrationIT {

    @Container
    final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.7");

    @Test
    void coreAndModulesEachHaveTheirOwnV1AndHistory() {
        for (int start = 1; start <= 2; start++) {
            try (ConfigurableApplicationContext app = start(TestModules.All.class)) {
                for (String namespace : new String[] {"core", "sample", "test_catalog", "test_orders"}) {
                    assertThat(count(app, "select count(*) from flyway_schema_history_" + namespace
                            + " where version = '1' and type = 'SQL' and success")).as(namespace).isEqualTo(1);
                }
                assertThat(count(app, "select count(*) from test_orders_orders")).isZero();
                assertThat(count(app, """
                        select count(*) from information_schema.tables
                        where table_name = 'flyway_schema_history'""")).isZero();
            }
        }
    }

    @Test
    void addingAModuleLaterMigratesItAndRemovingItKeepsItsTables() {
        try (ConfigurableApplicationContext app = start()) {
            assertThat(count(app, "select count(*) from modules where module_id like 'test-%'")).isZero();
        }
        try (ConfigurableApplicationContext app = start(TestModules.Catalog.class)) {
            app.getBean(JdbcClient.class)
                    .sql("insert into test_catalog_items values (gen_random_uuid())").update();
        }
        try (ConfigurableApplicationContext app = start()) {
            assertThat(count(app, "select count(*) from test_catalog_items")).isEqualTo(1);
        }
    }

    @Test
    void descriptorThatDoesNotMatchTheModuleStopsStartup() {
        assertThatThrownBy(() -> start(TestModules.MismatchedOrders.class).close())
                .hasStackTraceContaining("Module test-orders depends on [test-catalog]");
    }

    private ConfigurableApplicationContext start(Class<?>... modules) {
        return TestInstance.startDevelopment(postgres, "acme", modules);
    }

    private static int count(ConfigurableApplicationContext app, String sql) {
        return app.getBean(JdbcClient.class).sql(sql).query(Integer.class).single();
    }
}
