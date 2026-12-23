package com.medusa.core.modules.service;

import com.medusa.contracts.module.ModuleStatus;
import com.medusa.contracts.module.PermissionDefinition;
import com.medusa.core.authorization.PlatformPermissions;
import com.medusa.core.authorization.entity.Permission;
import com.medusa.core.authorization.repository.PermissionRepository;
import com.medusa.core.modules.ModuleDeclaration;
import com.medusa.core.modules.dto.PermissionGroup;
import com.medusa.core.security.CurrentUser;
import com.medusa.core.users.repository.UserRoleRepository;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Every permission, by the platform and each installed module, as offered on a role (decision 55). */
@Service
public class PermissionCatalog {

    private final PermissionRepository permissions;
    private final UserRoleRepository userRoles;
    private final InstalledModules modules;
    private final ModuleStatus moduleStatus;

    PermissionCatalog(PermissionRepository permissions, UserRoleRepository userRoles, InstalledModules modules,
            ModuleStatus moduleStatus) {
        this.permissions = permissions;
        this.userRoles = userRoles;
        this.modules = modules;
        this.moduleStatus = moduleStatus;
    }

    /** Marked with whether the caller holds each one, and so may give or take it. */
    @PreAuthorize("hasAuthority('" + PlatformPermissions.ROLE_READ + "')")
    @Transactional(readOnly = true)
    public List<PermissionGroup> groups(CurrentUser caller) {
        Set<String> held = userRoles.findPermissionKeys(caller.id());
        Map<String, String> descriptions = permissions.findAll(Sort.by("key")).stream()
                .collect(Collectors.toMap(Permission::getKey, Permission::getDescription, (a, b) -> a,
                        LinkedHashMap::new));
        List<PermissionGroup> groups = new ArrayList<>();
        Set<String> listed = new HashSet<>();
        List<PermissionGroup.Item> platform = new ArrayList<>();
        PlatformPermissions.DESCRIPTIONS.keySet().stream().sorted().forEach(key -> {
            listed.add(key);
            platform.add(new PermissionGroup.Item(key, descriptions.getOrDefault(key, key), held.contains(key)));
        });
        groups.add(new PermissionGroup("platform", "Platform", true, platform));
        for (ModuleDeclaration module : modules.all()) {
            List<PermissionGroup.Item> items = new ArrayList<>();
            for (PermissionDefinition definition : module.permissions()) {
                listed.add(definition.key());
                items.add(new PermissionGroup.Item(definition.key(), definition.description(),
                        held.contains(definition.key())));
            }
            if (!items.isEmpty()) {
                String id = module.descriptor().id();
                groups.add(new PermissionGroup(id, module.descriptor().name(), moduleStatus.isActive(id), items));
            }
        }
        List<PermissionGroup.Item> other = descriptions.entrySet().stream()
                .filter(entry -> !listed.contains(entry.getKey()))
                .map(entry -> new PermissionGroup.Item(entry.getKey(), entry.getValue(), held.contains(entry.getKey())))
                .toList();
        if (!other.isEmpty()) {
            groups.add(new PermissionGroup("", "Modules no longer installed", false, other));
        }
        return groups;
    }
}
