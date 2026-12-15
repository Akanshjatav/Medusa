package com.medusa.contracts.module;

/**
 * An entry in the application's navigation.
 *
 * @param moduleId the module that declares the entry
 * @param routeKey permanent identifier, such as {@code sample.records}. The frontend looks it up
 *     among its compiled routes; it is not a URL
 * @param label text shown to the user
 * @param requiredPermission key of the permission a user needs to see the entry
 */
public record NavigationDefinition(
        String moduleId, String routeKey, String label, String requiredPermission) {

    public NavigationDefinition {
        Definitions.requireModuleId(moduleId, "navigation module id");
        Definitions.requireKey(routeKey, "route key");
        Definitions.requireText(label, "navigation label", 100);
        Definitions.requireKey(requiredPermission, "navigation permission");
    }
}
