package com.medusa.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Needs Docker; reported as skipped when Docker is not available. */
@Testcontainers(disabledWithoutDocker = true)
class MedusaApplicationIT {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18.7");

    @Test
    void migratesCoreNamespaceOnFreshDatabaseAndOnRestart() {
        for (int start = 1; start <= 2; start++) {
            try (ConfigurableApplicationContext context = TestInstance.start(POSTGRES)) {
                JdbcClient jdbc = context.getBean(JdbcClient.class);
                assertThat(tableExists(jdbc, "platform_metadata")).isTrue();
                assertThat(tableExists(jdbc, "flyway_schema_history")).isFalse();
                assertThat(jdbc.sql("select count(*) from flyway_schema_history_core where success")
                        .query(Integer.class).single()).isEqualTo(5);
            }
        }
    }

    private static boolean tableExists(JdbcClient jdbc, String table) {
        return jdbc.sql("select to_regclass(:name) is not null")
                .param("name", "public." + table).query(Boolean.class).single();
    }
}
