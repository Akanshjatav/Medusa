package com.medusa.core.modules.dto;

import java.util.List;

/**
 * The permissions of the platform or of one module, as offered on a role.
 *
 * @param active false when the module is switched off: its permissions can still be given
 */
public record PermissionGroup(String moduleId, String name, boolean active, List<Item> permissions) {

    /** @param held whether the caller holds it, and so may give or take it */
    public record Item(String key, String description, boolean held) {
    }
}
