package com.medusa.application;

import com.medusa.core.authorization.entity.Role;
import com.medusa.core.authorization.entity.RolePermission;
import com.medusa.core.authorization.repository.PermissionRepository;
import com.medusa.core.authorization.repository.RolePermissionRepository;
import com.medusa.core.authorization.repository.RoleRepository;
import com.medusa.testmodules.ModuleResources;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Base64;
import java.util.stream.Stream;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Starts the application through {@code main}, on a random port, with a key made for this test run. */
final class TestInstance {

    static final String KEY_FILE = createKeyFile();

    private TestInstance() {
    }

    /** Extra arguments override the defaults given here. */
    /**
     * The test database. On a slow machine PostgreSQL can take more than the default minute to
     * report it is ready, which failed whole test classes before any test ran.
     */
    static PostgreSQLContainer postgres() {
        return new PostgreSQLContainer("postgres:18.7").withStartupTimeout(Duration.ofMinutes(5));
    }

    static ConfigurableApplicationContext start(PostgreSQLContainer postgres, String... arguments) {
        return start(postgres, new Class<?>[0], arguments);
    }

    private static ConfigurableApplicationContext start(
            PostgreSQLContainer postgres, Class<?>[] extraConfiguration, String... arguments) {
        Stream<String> defaults = Stream.of(
                "--server.port=0",
                "--management.server.port=0",
                "--medusa.instance.id=test",
                "--medusa.instance.public-base-url=http://localhost",
                "--medusa.security.jwt.private-key-file=" + KEY_FILE,
                "--spring.datasource.url=" + postgres.getJdbcUrl(),
                "--spring.datasource.username=" + postgres.getUsername(),
                "--spring.datasource.password=" + postgres.getPassword());
        Stream<String> kept = defaults.filter(argument -> Stream.of(arguments)
                .noneMatch(extra -> extra.startsWith(argument.substring(0, argument.indexOf('=') + 1))));
        Thread thread = Thread.currentThread();
        ClassLoader original = thread.getContextClassLoader();
        thread.setContextClassLoader(ModuleResources.Loader.with(original, extraConfiguration));
        try {
            return SpringApplication.from(MedusaApplication::main)
                    .with(extraConfiguration)
                    .run(Stream.concat(kept, Stream.of(arguments)).toArray(String[]::new))
                    .getApplicationContext();
        } finally {
            thread.setContextClassLoader(original);
        }
    }

    /** An instance with the dev profile's administrator, whose password is {@link TestApi#PASSWORD}. */
    static ConfigurableApplicationContext startDevelopment(
            PostgreSQLContainer postgres, String id, Class<?>... extraConfiguration) {
        return start(
                postgres,
                extraConfiguration,
                "--spring.profiles.active=dev",
                "--medusa.instance.id=" + id,
                "--medusa.instance.public-base-url=https://" + id + ".medusa.example",
                "--medusa.development.admin-password=" + TestApi.PASSWORD);
    }

    /** Adds a role with one permission, which the API cannot do, and returns the role's ID. */
    static String createRole(ConfigurableApplicationContext app, String code, String permissionKey) {
        Role role = app.getBean(RoleRepository.class).save(new Role(code, code, code));
        app.getBean(RolePermissionRepository.class).save(new RolePermission(
                role, app.getBean(PermissionRepository.class).findByKey(permissionKey).orElseThrow()));
        return role.getId().toString();
    }

    private static String createKeyFile() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            String body = Base64.getMimeEncoder()
                    .encodeToString(generator.generateKeyPair().getPrivate().getEncoded());
            Path file = Files.createTempFile("medusa-test-key", ".pem");
            file.toFile().deleteOnExit();
            Files.writeString(file, "-----BEGIN PRIVATE KEY-----\n" + body + "\n-----END PRIVATE KEY-----\n");
            return file.toString();
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
