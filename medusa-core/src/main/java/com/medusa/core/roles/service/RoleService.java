package com.medusa.core.roles.service;

import com.medusa.contracts.security.RoleReferences;
import com.medusa.core.audit.service.AuditService;
import com.medusa.core.authorization.PlatformPermissions;
import com.medusa.core.roles.dto.RoleChange;
import com.medusa.core.roles.dto.RoleDetailResponse;
import com.medusa.core.roles.dto.RoleRequest;
import com.medusa.core.roles.dto.RoleResponse;
import com.medusa.core.authorization.entity.Role;
import com.medusa.core.authorization.entity.Permission;
import com.medusa.core.authorization.entity.RolePermission;
import com.medusa.core.authorization.repository.PermissionRepository;
import com.medusa.core.authorization.repository.RolePermissionRepository;
import com.medusa.core.authorization.repository.RoleRepository;
import com.medusa.core.common.exception.ApiException;
import com.medusa.core.security.CurrentUser;
import com.medusa.core.users.repository.UserRoleRepository;
import com.medusa.core.users.service.HeldPermissions;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The organization's roles (decision 55). Its own slice, as it needs both roles and their holders. Built-in roles are shown but never changed. Nobody gives
 * or takes a permission they do not hold themselves, so a role can never be used to gain rights.
 */
@Service
public class RoleService {

    private final RoleRepository roles;
    private final PermissionRepository permissions;
    private final RolePermissionRepository grants;
    private final UserRoleRepository userRoles;
    private final ObjectProvider<RoleReferences> references;
    private final AuditService audit;
    private final HeldPermissions held;

    RoleService(RoleRepository roles, PermissionRepository permissions, RolePermissionRepository grants,
            UserRoleRepository userRoles, ObjectProvider<RoleReferences> references, AuditService audit, HeldPermissions held) {
        this.roles = roles;
        this.permissions = permissions;
        this.grants = grants;
        this.userRoles = userRoles;
        this.references = references;
        this.audit = audit;
        this.held = held;
    }

    @PreAuthorize("hasAuthority('" + PlatformPermissions.ROLE_READ + "')")
    @Transactional(readOnly = true)
    public List<RoleResponse> list(CurrentUser caller) {
        List<Role> available = roles.findAvailable(caller.organizationId());
        Map<UUID, Integer> counts = new HashMap<>();
        for (Object[] row : grants.findKeys(available.stream().map(Role::getId).toList())) {
            counts.merge((UUID) row[0], 1, Integer::sum);
        }
        Map<UUID, Long> holders = new HashMap<>();
        for (Object[] row : userRoles.countHolders(caller.organizationId())) {
            holders.put((UUID) row[0], (Long) row[1]);
        }
        return available.stream()
                .map(role -> RoleResponse.from(role, counts.getOrDefault(role.getId(), 0),
                        holders.getOrDefault(role.getId(), 0L)))
                .toList();
    }

    @PreAuthorize("hasAuthority('" + PlatformPermissions.ROLE_READ + "')")
    @Transactional(readOnly = true)
    public RoleDetailResponse get(CurrentUser caller, UUID id) {
        return describe(caller, roles.findAvailable(id, caller.organizationId()).orElseThrow(RoleService::notFound));
    }

    @PreAuthorize("hasAuthority('" + PlatformPermissions.ROLE_MANAGE + "')")
    @Transactional
    public RoleDetailResponse create(CurrentUser caller, RoleRequest request) {
        if (roles.codeTaken(request.code(), caller.organizationId())) {
            throw new ApiException(HttpStatus.CONFLICT, "ROLE_CODE_TAKEN", "A role with this code already exists.");
        }
        List<Permission> wanted = find(request.permissions());
        held.require(caller, request.permissions());
        Role role = roles.saveAndFlush(new Role(request.code(), request.name().strip(),
                text(request.description()), caller.organizationId()));
        grants.saveAll(wanted.stream().map(permission -> new RolePermission(role, permission)).toList());
        grants.flush();
        record(caller, "role.created", role, "permissions " + new TreeSet<>(request.permissions()));
        return describe(caller, role);
    }

    @PreAuthorize("hasAuthority('" + PlatformPermissions.ROLE_MANAGE + "')")
    @Transactional
    public RoleDetailResponse update(CurrentUser caller, UUID id, RoleChange change) {
        Role role = own(caller, id);
        List<RolePermission> current = grants.findByRole(role);
        Set<String> before = current.stream().map(grant -> grant.getPermission().getKey())
                .collect(Collectors.toCollection(TreeSet::new));
        List<Permission> wanted = find(change.permissions());
        Set<String> added = new TreeSet<>(change.permissions());
        added.removeAll(before);
        Set<String> removed = new TreeSet<>(before);
        removed.removeAll(change.permissions());
        Set<String> touched = new HashSet<>(added);
        touched.addAll(removed);
        held.require(caller, touched);

        String name = change.name().strip();
        String description = text(change.description());
        boolean renamed = !name.equals(role.getName()) || !description.equals(role.getDescription());
        if (!renamed && touched.isEmpty()) {
            return describe(caller, role);
        }
        role.rename(name, description);
        grants.deleteAll(current.stream().filter(grant -> removed.contains(grant.getPermission().getKey())).toList());
        grants.saveAll(wanted.stream().filter(permission -> added.contains(permission.getKey()))
                .map(permission -> new RolePermission(role, permission)).toList());
        roles.flush();
        record(caller, "role.changed", role, limit("added " + added + ", removed " + removed
                + (renamed ? ", renamed" : "")));
        return describe(caller, role);
    }

    /** Only a role nobody holds and nothing names. */
    @PreAuthorize("hasAuthority('" + PlatformPermissions.ROLE_MANAGE + "')")
    @Transactional
    public void delete(CurrentUser caller, UUID id) {
        Role role = own(caller, id);
        if (userRoles.existsByRoleId(role.getId())) {
            throw new ApiException(HttpStatus.CONFLICT, "ROLE_IN_USE",
                    "People still hold this role. Take it away from them first.");
        }
        List<String> named = references.orderedStream()
                .flatMap(module -> module.roleReferences(caller.organizationId(), role.getCode()).stream())
                .toList();
        if (!named.isEmpty()) {
            throw new ApiException(HttpStatus.CONFLICT, "ROLE_IN_USE",
                    limit("The role is still named by: " + String.join("; ", named) + "."));
        }
        List<RolePermission> current = grants.findByRole(role);
        Set<String> had = current.stream().map(grant -> grant.getPermission().getKey())
                .collect(Collectors.toCollection(TreeSet::new));
        held.require(caller, had);
        grants.deleteAll(current);
        grants.flush();
        roles.delete(role);
        roles.flush();
        record(caller, "role.deleted", role, limit("permissions " + had));
    }

    private Role own(CurrentUser caller, UUID id) {
        return roles.lockOwn(id, caller.organizationId()).orElseThrow(() -> roles
                .findAvailable(id, caller.organizationId())
                .map(found -> new ApiException(HttpStatus.CONFLICT, "BUILT_IN_ROLE",
                        "A built-in role cannot be changed or deleted."))
                .orElseGet(RoleService::notFound));
    }

    private List<Permission> find(Set<String> keys) {
        List<Permission> found = new ArrayList<>();
        List<String> unknown = new ArrayList<>();
        for (String key : new TreeSet<>(keys)) {
            permissions.findByKey(key).ifPresentOrElse(found::add, () -> unknown.add(key));
        }
        if (!unknown.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "UNKNOWN_PERMISSION",
                    limit("There is no permission " + String.join(", ", unknown) + "."));
        }
        return found;
    }

    private RoleDetailResponse describe(CurrentUser caller, Role role) {
        List<String> keys = grants.findByRole(role).stream().map(grant -> grant.getPermission().getKey())
                .sorted().toList();
        return new RoleDetailResponse(role.getId(), role.getCode(), role.getName(), role.getDescription(),
                role.isBuiltIn(), keys, userRoles.findHolders(role.getId(), caller.organizationId()),
                role.getUpdatedAt());
    }

    private void record(CurrentUser caller, String action, Role role, String detail) {
        audit.record(action, caller.id(), caller.organizationId(), "role:" + role.getId(), detail);
    }

    private static String text(String value) {
        return value == null ? "" : value.strip();
    }

    private static String limit(String text) {
        return text.length() <= 500 ? text : text.substring(0, 497) + "...";
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "ROLE_NOT_FOUND", "There is no such role in your organization.");
    }
}
