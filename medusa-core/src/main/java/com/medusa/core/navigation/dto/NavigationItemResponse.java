package com.medusa.core.navigation.dto;

import com.medusa.contracts.module.NavigationDefinition;

/**
 * @param moduleName the module's display name, which the menu uses to group its entries
 * @param routeKey identifier that the frontend looks up among its compiled routes; not a URL
 */
public record NavigationItemResponse(String moduleId, String moduleName, String routeKey, String label) {

    public static NavigationItemResponse from(String moduleName, NavigationDefinition definition) {
        return new NavigationItemResponse(
                definition.moduleId(), moduleName, definition.routeKey(), definition.label());
    }
}
