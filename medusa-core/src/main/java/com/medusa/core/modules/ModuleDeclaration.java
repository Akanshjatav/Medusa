package com.medusa.core.modules;

import com.medusa.contracts.module.ConfigurationDefinition;
import com.medusa.contracts.module.ModuleDependency;
import com.medusa.contracts.module.ModuleDescriptor;
import com.medusa.contracts.module.NavigationDefinition;
import com.medusa.contracts.module.PermissionDefinition;
import com.medusa.contracts.module.PlatformContract;
import com.medusa.contracts.module.PlatformModule;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * Everything one module declares, read once and checked. The definition types check themselves;
 * this class checks how they fit together. Rules that involve several modules belong to the module
 * registry.
 */
public record ModuleDeclaration(
        ModuleDescriptor descriptor,
        List<ModuleDependency> dependencies,
        List<PermissionDefinition> permissions,
        List<NavigationDefinition> navigation,
        List<ConfigurationDefinition> configurations) {

    /** Key prefix that only the platform itself may use. */
    private static final String RESERVED_PREFIX = "platform.";

    public ModuleDeclaration {
        if (descriptor == null) {
            throw new InvalidModuleException("A module has no descriptor");
        }
        dependencies = copy(descriptor, "dependencies", dependencies);
        permissions = copy(descriptor, "permissions", permissions);
        navigation = copy(descriptor, "navigation", navigation);
        configurations = copy(descriptor, "configurations", configurations);

        requireCompatibleContract(descriptor);
        requireUnique(descriptor, "dependency", dependencies, ModuleDependency::moduleId);
        requireOwnUniqueKeys(descriptor, "permission", permissions, PermissionDefinition::key);
        requireOwnUniqueKeys(descriptor, "route", navigation, NavigationDefinition::routeKey);
        requireOwnUniqueKeys(descriptor, "configuration", configurations, ConfigurationDefinition::key);

        for (ModuleDependency dependency : dependencies) {
            if (dependency.moduleId().equals(descriptor.id())) {
                throw invalid(descriptor, "depends on itself");
            }
        }
        for (NavigationDefinition entry : navigation) {
            if (!entry.moduleId().equals(descriptor.id())) {
                throw invalid(descriptor, "declares navigation for another module: " + entry.moduleId());
            }
            if (permissions.stream().noneMatch(permission -> permission.key().equals(entry.requiredPermission()))) {
                throw invalid(descriptor, "has navigation that needs a permission it does not declare: "
                        + entry.requiredPermission());
            }
        }
    }

    /**
     * Reads a module's declarations.
     *
     * @throws InvalidModuleException if they contradict each other or the platform's rules
     */
    public static ModuleDeclaration of(PlatformModule module) {
        return new ModuleDeclaration(
                module.descriptor(),
                module.dependencies(),
                module.permissions(),
                module.navigation(),
                module.configurations());
    }

    private static <T> List<T> copy(ModuleDescriptor descriptor, String what, List<T> values) {
        try {
            return List.copyOf(values);
        } catch (NullPointerException exception) {
            throw invalid(descriptor, "returns null in its " + what);
        }
    }

    private static void requireCompatibleContract(ModuleDescriptor descriptor) {
        if (!major(descriptor.contractVersion()).equals(major(PlatformContract.VERSION))) {
            throw invalid(descriptor, "was built for contract version " + descriptor.contractVersion()
                    + ", but this platform provides " + PlatformContract.VERSION);
        }
    }

    private static String major(String version) {
        return version.substring(0, version.indexOf('.'));
    }

    private static <T> void requireOwnUniqueKeys(
            ModuleDescriptor descriptor, String what, List<T> values, Function<T, String> key) {
        requireUnique(descriptor, what, values, key);
        for (T value : values) {
            if (key.apply(value).startsWith(RESERVED_PREFIX)) {
                throw invalid(descriptor, "uses a " + what + " key reserved for the platform: " + key.apply(value));
            }
        }
    }

    private static <T> void requireUnique(
            ModuleDescriptor descriptor, String what, List<T> values, Function<T, String> key) {
        Set<String> seen = new HashSet<>();
        for (T value : values) {
            if (!seen.add(key.apply(value))) {
                throw invalid(descriptor, "declares the same " + what + " twice: " + key.apply(value));
            }
        }
    }

    private static InvalidModuleException invalid(ModuleDescriptor descriptor, String problem) {
        return new InvalidModuleException("Module " + descriptor.id() + " " + problem);
    }
}
