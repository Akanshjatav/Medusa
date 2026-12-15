package com.medusa.contracts.module;

/** Where a configuration value can be set. */
public enum ConfigurationScope {
    /** One value for the whole instance. */
    PLATFORM,
    /** A value for one organization, which replaces the platform value there. */
    ORGANIZATION
}
