package com.medusa.core.modules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.medusa.contracts.module.ConfigurationConstraints;
import com.medusa.contracts.module.ConfigurationDefinition;
import com.medusa.contracts.module.ConfigurationScope;
import com.medusa.contracts.module.ConfigurationType;
import com.medusa.contracts.module.ModuleDependency;
import com.medusa.contracts.module.ModuleDescriptor;
import com.medusa.contracts.module.NavigationDefinition;
import com.medusa.contracts.module.PermissionDefinition;
import com.medusa.contracts.module.PlatformContract;
import com.medusa.contracts.module.PlatformModule;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

class ModuleDeclarationTest {

    private static final PermissionDefinition READ = new PermissionDefinition("demo.item.read", "View items");
    private static final NavigationDefinition ITEMS =
            new NavigationDefinition("medusa-demo", "demo.items", "Items", "demo.item.read");
    private static final ConfigurationDefinition PAGE_SIZE = new ConfigurationDefinition(
            "demo.items.pageSize", "Items per page", ConfigurationType.INTEGER, "20", true,
            Set.of(ConfigurationScope.PLATFORM), ConfigurationConstraints.range(1, 100));

    @Test
    void readsEverythingAModuleDeclares() {
        ModuleDeclaration declaration = ModuleDeclaration.of(new PlatformModule() {
            @Override
            public ModuleDescriptor descriptor() {
                return describe(PlatformContract.VERSION);
            }

            @Override
            public List<ModuleDependency> dependencies() {
                return List.of(new ModuleDependency("medusa-other"));
            }

            @Override
            public List<PermissionDefinition> permissions() {
                return List.of(READ);
            }

            @Override
            public List<NavigationDefinition> navigation() {
                return List.of(ITEMS);
            }

            @Override
            public List<ConfigurationDefinition> configurations() {
                return List.of(PAGE_SIZE);
            }
        });

        assertThat(declaration.descriptor().id()).isEqualTo("medusa-demo");
        assertThat(declaration.dependencies()).extracting(ModuleDependency::moduleId).containsExactly("medusa-other");
        assertThat(declaration.permissions()).containsExactly(READ);
        assertThat(declaration.navigation()).containsExactly(ITEMS);
        assertThat(declaration.configurations()).containsExactly(PAGE_SIZE);
    }

    @Test
    void aModuleOnlyHasToDescribeItself() {
        PlatformModule minimal = () -> describe(PlatformContract.VERSION);

        assertThat(ModuleDeclaration.of(minimal).permissions()).isEmpty();
    }

    @Test
    void laterChangesToAModulesListsHaveNoEffect() {
        List<PermissionDefinition> permissions = new ArrayList<>(List.of(READ));
        ModuleDeclaration declaration = declare(List.of(), permissions, List.of(), List.of());

        permissions.clear();

        assertThat(declaration.permissions()).containsExactly(READ);
    }

    @Test
    void acceptsTheSameMajorContractVersionOnly() {
        assertThat(ModuleDeclaration.of(() -> describe("1.7")).descriptor().contractVersion()).isEqualTo("1.7");
        assertInvalid(() -> ModuleDeclaration.of(() -> describe("2.0")), "contract version 2.0");
    }

    @Test
    void rejectsDuplicatesWithinAModule() {
        ModuleDependency other = new ModuleDependency("medusa-other");
        assertInvalid(() -> declare(List.of(other, other), List.of(), List.of(), List.of()), "medusa-other");
        assertInvalid(() -> declare(List.of(), List.of(READ, READ), List.of(), List.of()), "demo.item.read");
        assertInvalid(() -> declare(List.of(), List.of(), List.of(ITEMS, ITEMS), List.of()), "demo.items");
        assertInvalid(
                () -> declare(List.of(), List.of(), List.of(), List.of(PAGE_SIZE, PAGE_SIZE)), "demo.items.pageSize");
    }

    @Test
    void rejectsDeclarationsThatDoNotBelongToTheModule() {
        assertInvalid(() -> declare(
                List.of(new ModuleDependency("medusa-demo")), List.of(), List.of(), List.of()), "depends on itself");
        assertInvalid(() -> declare(
                List.of(), List.of(new PermissionDefinition("platform.user.read", "Taken")), List.of(), List.of()),
                "reserved");
        assertInvalid(() -> declare(
                List.of(), List.of(),
                List.of(new NavigationDefinition("medusa-other", "demo.items", "Items", "demo.item.read")), List.of()),
                "another module");
        assertInvalid(() -> declare(List.of(), List.of(), List.of(ITEMS), List.of()), "does not declare");
    }

    @Test
    void rejectsNullsWithAClearMessage() {
        assertInvalid(() -> ModuleDeclaration.of(() -> null), "no descriptor");
        assertInvalid(() -> declare(List.of(), null, List.of(), List.of()), "null in its permissions");
        assertInvalid(
                () -> declare(List.of(), Arrays.asList(READ, null), List.of(), List.of()), "null in its permissions");
    }

    private static ModuleDeclaration declare(
            List<ModuleDependency> dependencies,
            List<PermissionDefinition> permissions,
            List<NavigationDefinition> navigation,
            List<ConfigurationDefinition> configurations) {
        return new ModuleDeclaration(
                describe(PlatformContract.VERSION), dependencies, permissions, navigation, configurations);
    }

    private static ModuleDescriptor describe(String contractVersion) {
        return new ModuleDescriptor("medusa-demo", "Demo", "A module for tests", "1.0.0", contractVersion);
    }

    private static void assertInvalid(ThrowingCallable action, String message) {
        assertThatThrownBy(action).isInstanceOf(InvalidModuleException.class).hasMessageContaining(message);
    }
}
