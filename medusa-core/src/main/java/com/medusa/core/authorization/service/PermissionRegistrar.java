package com.medusa.core.authorization.service;

import com.medusa.core.authorization.entity.Permission;
import com.medusa.core.authorization.entity.Role;
import com.medusa.core.authorization.entity.RolePermission;
import com.medusa.core.authorization.repository.PermissionRepository;
import com.medusa.core.authorization.repository.RolePermissionRepository;
import com.medusa.core.authorization.repository.RoleRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stores permissions declared in code and grants them to the built-in administrator role. Safe to
 * repeat. Permissions are never deleted, because roles may still refer to them.
 */
@Service
public class PermissionRegistrar {

    private final RoleRepository roles;
    private final PermissionRepository permissions;
    private final RolePermissionRepository rolePermissions;

    PermissionRegistrar(
            RoleRepository roles,
            PermissionRepository permissions,
            RolePermissionRepository rolePermissions) {
        this.roles = roles;
        this.permissions = permissions;
        this.rolePermissions = rolePermissions;
    }

    @Transactional
    public void register(String key, String description) {
        Role administrator = roles.findByCode(PlatformRoleSynchronizer.ADMINISTRATOR_ROLE).orElseThrow();
        Permission permission = permissions.findByKey(key)
                .orElseGet(() -> permissions.save(new Permission(key, description)));
        permission.describe(description);
        if (!rolePermissions.existsByRoleAndPermission(administrator, permission)) {
            rolePermissions.save(new RolePermission(administrator, permission));
        }
    }
}
