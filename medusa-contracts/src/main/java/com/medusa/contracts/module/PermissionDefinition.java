package com.medusa.contracts.module;

/**
 * A permission that the module checks.
 *
 * @param key permanent identifier, such as {@code sample.record.read}
 * @param description what the permission allows
 */
public record PermissionDefinition(String key, String description) {

    public PermissionDefinition {
        Definitions.requireKey(key, "permission key");
        Definitions.requireText(description, "permission description", 500);
    }
}
