package com.medusa.core.roles.dto;

import com.medusa.core.authorization.entity.Role;
import java.time.Instant;
import java.util.UUID;

/** A role in a list: built in or the organization's own, with how many permissions and people. */
public record RoleResponse(UUID id, String code, String name, String description, boolean builtIn,
        int permissionCount, long holderCount, Instant updatedAt) {

    public static RoleResponse from(Role role, int permissionCount, long holderCount) {
        return new RoleResponse(role.getId(), role.getCode(), role.getName(), role.getDescription(),
                role.isBuiltIn(), permissionCount, holderCount, role.getUpdatedAt());
    }
}
