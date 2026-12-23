package com.medusa.core.modules.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.medusa.contracts.module.ModuleDependency;
import com.medusa.contracts.module.ModuleDescriptor;
import com.medusa.contracts.module.PermissionDefinition;
import com.medusa.contracts.module.PlatformContract;
import com.medusa.contracts.module.PlatformModule;
import com.medusa.core.modules.InvalidModuleException;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class InstalledModulesTest {

    @Test
    void ordersModulesById() {
        InstalledModules modules = install(module("b-module", null), module("a-module", null, "b-module"));

        assertThat(modules.all()).extracting(module -> module.descriptor().id())
                .containsExactly("a-module", "b-module");
        assertThat(modules.find("c-module")).isEmpty();
    }

    @Test
    void rejectsTheSameModuleIdTwice() {
        assertThatThrownBy(() -> install(module("a-module", null), module("a-module", null)))
                .isInstanceOf(InvalidModuleException.class).hasMessageContaining("a-module");
    }

    @Test
    void rejectsAKeyDeclaredByTwoModules() {
        assertThatThrownBy(() -> install(module("a-module", "item.read"), module("b-module", "item.read")))
                .isInstanceOf(InvalidModuleException.class)
                .hasMessageContaining("a-module").hasMessageContaining("b-module").hasMessageContaining("item.read");
    }

    @Test
    void rejectsCircularDependencies() {
        assertThatThrownBy(() -> install(
                module("a-module", null, "b-module"),
                module("b-module", null, "c-module"),
                module("c-module", null, "a-module")))
                .isInstanceOf(InvalidModuleException.class).hasMessageContaining("circle");
    }

    @Test
    void acceptsTwoModulesThatShareADependency() {
        assertThat(install(
                module("a-module", null, "b-module", "c-module"),
                module("b-module", null, "d-module"),
                module("c-module", null, "d-module"),
                module("d-module", null)).all()).hasSize(4);
    }

    @Test
    void stopsWhenAnInstalledDependencyIsTooOldOrTooNew() {
        assertThat(install(versioned("a-module", "1.0.0", new ModuleDependency("b-module", "1.2.0")),
                versioned("b-module", "1.4.1")).all()).hasSize(2);

        assertThatThrownBy(() -> install(versioned("a-module", "1.0.0", new ModuleDependency("b-module", "1.2.0")),
                versioned("b-module", "1.1.9")))
                .isInstanceOf(InvalidModuleException.class)
                .hasMessage("Module a-module needs b-module 1.2.0 or a later 1.x version, but b-module 1.1.9 is installed.");
        assertThatThrownBy(() -> install(versioned("a-module", "1.0.0", new ModuleDependency("b-module", "1.2.0")),
                versioned("b-module", "2.0.0")))
                .isInstanceOf(InvalidModuleException.class).hasMessageContaining("b-module 2.0.0 is installed");
    }

    @Test
    void leavesAMissingDependencyToActivation() {
        assertThat(install(versioned("a-module", "1.0.0", new ModuleDependency("b-module", "1.2.0"))).all())
                .hasSize(1);
    }

    private static PlatformModule versioned(String id, String version, ModuleDependency... dependencies) {
        return new PlatformModule() {
            @Override
            public ModuleDescriptor descriptor() {
                return new ModuleDescriptor(id, id, "A module for tests", version, PlatformContract.VERSION);
            }

            @Override
            public List<ModuleDependency> dependencies() {
                return List.of(dependencies);
            }
        };
    }

    private static InstalledModules install(PlatformModule... modules) {
        return new InstalledModules(Arrays.asList(modules));
    }

    private static PlatformModule module(String id, String permissionKey, String... dependencies) {
        return new PlatformModule() {
            @Override
            public ModuleDescriptor descriptor() {
                return new ModuleDescriptor(id, id, "A module for tests", "1.0.0", PlatformContract.VERSION);
            }

            @Override
            public List<ModuleDependency> dependencies() {
                return Arrays.stream(dependencies).map(ModuleDependency::new).toList();
            }

            @Override
            public List<PermissionDefinition> permissions() {
                return permissionKey == null ? List.of() : List.of(new PermissionDefinition(permissionKey, "Test"));
            }
        };
    }
}
