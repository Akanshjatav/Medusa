package com.medusa.application.migration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.medusa.contracts.module.ModuleDependency;
import com.medusa.contracts.module.ModuleDescriptor;
import com.medusa.contracts.module.PlatformContract;
import com.medusa.core.modules.InvalidModuleException;
import com.medusa.core.modules.ModuleDeclaration;
import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

class ModuleMigrationDescriptorsTest {

    @Test
    void ordersCoreFirstThenModulesAfterTheirDependencies() {
        // b-module has no tables, but still puts a-module after c-module.
        ModuleMigrationDescriptors descriptors = descriptors(
                withTables("a-module", "a", "b-module, absent-module"),
                parse("moduleId=b-module\ndependsOn=c-module"),
                withTables("c-module", "c", ""));

        assertThat(descriptors.namespaces()).extracting(MigrationNamespace::id)
                .containsExactly("medusa-core", "c-module", "a-module");
    }

    @Test
    void rejectsCirclesAndDuplicateModules() {
        assertInvalid(() -> descriptors(withTables("a-module", "a", "b-module"), withTables("b-module", "b", "a-module")),
                "circle");
        assertInvalid(() -> descriptors(withTables("a-module", "a", ""), withTables("a-module", "b", "")), "same module ID");
    }

    @Test
    void rejectsNamespacesThatAreAlreadyTaken() {
        assertInvalid(() -> descriptors(withTables("a-module", "same", ""), withTables("b-module", "same", "")), "taken");
        assertInvalid(() -> descriptors(withTables("a-module", "core", "")), "taken");
    }

    @Test
    void rejectsIncompleteOrUnsafeFiles() {
        assertInvalid(() -> parse("dependsOn=b-module"), "no moduleId");
        assertInvalid(() -> parse("moduleId=a-module\nhistoryTabel=x"), "unknown key");
        assertInvalid(() -> parse("moduleId=a-module\nhistoryTable=flyway_schema_history_a"), "or neither");
        for (String location : List.of("classpath:db/migration", "classpath:db/migration/core/a", "filesystem:/tmp")) {
            assertInvalid(() -> parse("moduleId=a-module\nhistoryTable=flyway_schema_history_a\nmigrationLocation="
                    + location), "migrationLocation");
        }
        for (String table : List.of("flyway_schema_history", "users", "flyway_schema_history_" + "a".repeat(36))) {
            assertInvalid(() -> parse("moduleId=a-module\nmigrationLocation=classpath:db/migration/a\nhistoryTable="
                    + table), "historyTable");
        }
    }

    @Test
    void verifierComparesDescriptorsWithModules() {
        ModuleMigrationDescriptor descriptor = withTables("a-module", "a", "b-module");

        ModuleMigrationVerifier.verify(List.of(module("a-module", "b-module")), List.of(descriptor));
        assertInvalid(() -> ModuleMigrationVerifier.verify(List.of(module("a-module")), List.of(descriptor)),
                "depends on");
        assertInvalid(() -> ModuleMigrationVerifier.verify(List.of(module("a-module")), List.of()),
                "has no META-INF/medusa/module.properties");
        assertInvalid(() -> ModuleMigrationVerifier.verify(List.of(), List.of(descriptor)), "no PlatformModule bean");
    }

    private static ModuleMigrationDescriptors descriptors(ModuleMigrationDescriptor... descriptors) {
        return new ModuleMigrationDescriptors(List.of(descriptors));
    }

    private static ModuleMigrationDescriptor withTables(String id, String namespace, String dependsOn) {
        return parse("moduleId=" + id + "\nmigrationLocation=classpath:db/migration/" + namespace
                + "\nhistoryTable=flyway_schema_history_" + namespace + "\ndependsOn=" + dependsOn);
    }

    private static ModuleMigrationDescriptor parse(String content) {
        Properties properties = new Properties();
        try {
            properties.load(new StringReader(content));
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
        return ModuleMigrationDescriptor.from(properties, "module.properties");
    }

    private static ModuleDeclaration module(String id, String... dependencies) {
        return new ModuleDeclaration(
                new ModuleDescriptor(id, id, "A module for tests", "1.0.0", PlatformContract.VERSION),
                Arrays.stream(dependencies).map(ModuleDependency::new).toList(),
                List.of(), List.of(), List.of());
    }

    private static void assertInvalid(ThrowingCallable action, String message) {
        assertThatThrownBy(action).isInstanceOf(InvalidModuleException.class).hasMessageContaining(message);
    }
}
