package com.medusa.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.medusa.core.users.entity.User;
import com.medusa.core.users.repository.UserRepository;
import com.medusa.core.users.repository.UserRoleRepository;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Needs Docker; reported as skipped when Docker is not available. Each test gets a fresh database. */
@Testcontainers(disabledWithoutDocker = true)
class IdentityBootstrapIT {

    @Container
    final PostgreSQLContainer postgres = TestInstance.postgres();

    @Test
    void devProfileCreatesOneAdministratorAndLeavesItAloneOnRestart() {
        String originalHash;
        try (ConfigurableApplicationContext context = start("dev", "first-password")) {
            User admin = context.getBean(UserRepository.class).findByUsername("admin").orElseThrow();
            originalHash = admin.getPasswordHash();

            assertThat(admin.getId().version()).isEqualTo(7);
            assertThat(originalHash).startsWith("$2").doesNotContain("first-password");
            assertThat(context.getBean(PasswordEncoder.class).matches("first-password", originalHash)).isTrue();
            assertThat(context.getBean(UserRoleRepository.class).findPermissionKeys(admin.getId()))
                    .filteredOn(key -> key.startsWith("platform."))
                    .containsExactlyInAnyOrder(
                            "platform.user.read",
                            "platform.user.create",
                            "platform.user.activate",
                            "platform.user.deactivate",
                            "platform.user.assign-roles",
                            "platform.user.reset-password",
                            "platform.event.read",
                            "platform.event.retry",
                            "platform.webhook.manage",
                            "platform.system.read",
                            "platform.role.read",
                            "platform.role.manage",
                            "platform.module.read",
                            "platform.module.activate",
                            "platform.module.deactivate",
                            "platform.configuration.read",
                            "platform.configuration.update",
                            "platform.metadata.read",
                            "platform.metadata.manage",
                            "platform.view.share",
                            "platform.configuration.export",
                            "platform.configuration.import");
            assertThat(context.getBean(JdbcClient.class).sql("""
                    select o.code from user_organizations uo
                    join organizations o on o.id = uo.organization_id
                    where uo.user_id = :id""").param("id", admin.getId()).query(String.class).list())
                    .containsExactly("default");
        }

        try (ConfigurableApplicationContext context = start("dev", "second-password")) {
            JdbcClient jdbc = context.getBean(JdbcClient.class);
            assertThat(context.getBean(UserRepository.class).findAll())
                    .singleElement().extracting(User::getPasswordHash).isEqualTo(originalHash);
            assertThat(count(jdbc, "organizations")).isEqualTo(1);
            assertThat(count(jdbc, "roles")).isEqualTo(1);
            assertThat(count(jdbc, "user_roles")).isEqualTo(1);
            assertThat(count(jdbc, "permissions where permission_key like 'platform.%'")).isEqualTo(22);
            assertThat(count(jdbc, "role_permissions")).isEqualTo(count(jdbc, "permissions"));
        }
    }

    @Test
    void otherProfilesRegisterPermissionsButCreateNoUsers() {
        try (ConfigurableApplicationContext context = start("production", "unused")) {
            JdbcClient jdbc = context.getBean(JdbcClient.class);
            assertThat(count(jdbc, "permissions where permission_key like 'platform.%'")).isEqualTo(22);
            assertThat(count(jdbc, "users")).isZero();
            assertThat(count(jdbc, "organizations")).isZero();
        }
    }

    /** Decision 56: the first administrator outside dev, once, from a password file. */
    @Test
    void theFirstAdministratorComesFromAPasswordFileOnlyWhileThereAreNoUsers() throws Exception {
        Path file = Files.createTempFile("medusa-first-admin", ".txt");
        try {
            Files.writeString(file, "short\n");
            assertThatThrownBy(() -> startWithAdmin(file)).hasStackTraceContaining("12 to 72 characters");
            assertThatThrownBy(() -> TestInstance.start(postgres, "--spring.profiles.active=production",
                    "--medusa.initial-admin.username=owner"))
                    .hasStackTraceContaining("needs email and password-file");

            Files.writeString(file, "a first long password\n");
            String hash;
            try (ConfigurableApplicationContext context = startWithAdmin(file)) {
                User owner = context.getBean(UserRepository.class).findByUsername("owner").orElseThrow();
                assertThat(owner.isMustChangePassword()).isTrue();
                assertThat(context.getBean(PasswordEncoder.class)
                        .matches("a first long password", owner.getPasswordHash())).isTrue();
                assertThat(context.getBean(UserRoleRepository.class).findRoleCodes(owner.getId()))
                        .containsExactly("platform-administrator");
                hash = owner.getPasswordHash();
            }

            Files.writeString(file, "another long password\n");
            try (ConfigurableApplicationContext context = startWithAdmin(file)) {
                JdbcClient jdbc = context.getBean(JdbcClient.class);
                assertThat(count(jdbc, "users")).isEqualTo(1);
                assertThat(count(jdbc, "organizations")).isEqualTo(1);
                assertThat(context.getBean(UserRepository.class).findByUsername("owner").orElseThrow()
                        .getPasswordHash()).isEqualTo(hash);
            }
        } finally {
            Files.deleteIfExists(file);
        }
    }

    private ConfigurableApplicationContext startWithAdmin(Path file) {
        return TestInstance.start(postgres, "--spring.profiles.active=production",
                "--medusa.initial-admin.username=Owner",
                "--medusa.initial-admin.email=owner@example.com",
                "--medusa.initial-admin.password-file=" + file);
    }

    @Test
    void usernamesAreUniqueRegardlessOfCase() {
        try (ConfigurableApplicationContext context = start("production", "unused")) {
            UserRepository users = context.getBean(UserRepository.class);
            users.saveAndFlush(new User("sam", "sam@example.com", "hash"));

            assertThatThrownBy(() -> users.saveAndFlush(new User("SAM", "other@example.com", "hash")))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }
    }

    private ConfigurableApplicationContext start(String profile, String adminPassword) {
        return TestInstance.start(
                postgres,
                "--spring.profiles.active=" + profile,
                "--medusa.development.admin-password=" + adminPassword);
    }

    private static int count(JdbcClient jdbc, String table) {
        return jdbc.sql("select count(*) from " + table).query(Integer.class).single();
    }
}
