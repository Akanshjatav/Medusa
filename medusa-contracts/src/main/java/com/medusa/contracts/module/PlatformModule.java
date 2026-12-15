package com.medusa.contracts.module;

import java.util.List;

/**
 * The one thing a business module must implement, as a Spring bean. It describes the module; it
 * does no work itself.
 *
 * <p>This interface stays small. Future optional capabilities get their own interfaces, so modules
 * written for this version keep working.
 */
public interface PlatformModule {

    ModuleDescriptor descriptor();

    /** Modules that must be present and active before this one can be activated. */
    default List<ModuleDependency> dependencies() {
        return List.of();
    }

    default List<PermissionDefinition> permissions() {
        return List.of();
    }

    /** Navigation entries, in display order. */
    default List<NavigationDefinition> navigation() {
        return List.of();
    }

    default List<ConfigurationDefinition> configurations() {
        return List.of();
    }
}
