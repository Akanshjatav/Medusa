package com.medusa.testmodules;

import com.medusa.contracts.module.ModuleDependency;
import com.medusa.contracts.module.ModuleDescriptor;
import com.medusa.contracts.module.PermissionDefinition;
import com.medusa.contracts.module.PlatformContract;
import com.medusa.contracts.module.PlatformModule;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

/**
 * Modules that exist only in tests. This package is outside the application's component scan, so a
 * test adds them by passing one of these configurations to the application.
 */
public final class TestModules {

    private TestModules() {
    }

    /** Version 2 of orders, without the catalog it needs. */
    @ModuleResources("test-orders")
    @Configuration(proxyBeanMethods = false)
    public static class OrdersWithoutCatalog {

        @Bean
        PlatformModule orders() {
            return new Orders("2.0.0");
        }
    }

    @ModuleResources("test-catalog")
    @Configuration(proxyBeanMethods = false)
    public static class Catalog {

        @Bean
        PlatformModule catalog() {
            return new PlatformModule() {
                @Override
                public ModuleDescriptor descriptor() {
                    return describe("test-catalog", "1.0.0");
                }

                @Override
                public List<PermissionDefinition> permissions() {
                    return List.of(new PermissionDefinition("catalog.item.read", "View catalog items"));
                }
            };
        }
    }

    /** Catalog, orders (which needs catalog), and a module that needs one that is not installed. */
    @ModuleResources({"test-catalog", "test-orders", "test-incomplete"})
    @Configuration(proxyBeanMethods = false)
    @Import(Catalog.class)
    public static class All {

        @Bean
        PlatformModule orders() {
            return new Orders("1.0.0");
        }

        @Bean
        PlatformModule incomplete() {
            return new PlatformModule() {
                @Override
                public ModuleDescriptor descriptor() {
                    return describe("test-incomplete", "1.0.0");
                }

                @Override
                public List<ModuleDependency> dependencies() {
                    return List.of(new ModuleDependency("test-absent"));
                }
            };
        }
    }

    /** Its descriptor leaves out the dependency that the module declares. */
    @ModuleResources("test-orders-mismatched")
    @Configuration(proxyBeanMethods = false)
    public static class MismatchedOrders {

        @Bean
        PlatformModule orders() {
            return new Orders("1.0.0");
        }
    }

    private record Orders(String version) implements PlatformModule {

        @Override
        public ModuleDescriptor descriptor() {
            return describe("test-orders", version);
        }

        @Override
        public List<ModuleDependency> dependencies() {
            return List.of(new ModuleDependency("test-catalog"));
        }
    }

    private static ModuleDescriptor describe(String id, String version) {
        return new ModuleDescriptor(id, id, "A module for tests", version, PlatformContract.VERSION);
    }
}
