package com.medusa.core.users.service;

import com.medusa.core.authorization.repository.RolePermissionRepository;
import com.medusa.core.common.exception.ApiException;
import com.medusa.core.security.CurrentUser;
import com.medusa.core.users.repository.UserRoleRepository;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Nobody hands out rights they lack (decision 55): giving or taking a permission on a role, or a role
 * to a person, needs every permission involved.
 */
@Component
public class HeldPermissions {

    private final UserRoleRepository userRoles;
    private final RolePermissionRepository grants;

    HeldPermissions(UserRoleRepository userRoles, RolePermissionRepository grants) {
        this.userRoles = userRoles;
        this.grants = grants;
    }

    /** Refuses with 403 when the caller does not hold every one of the permissions. */
    public void require(CurrentUser caller, Collection<String> keys) {
        Set<String> held = userRoles.findPermissionKeys(caller.id());
        List<String> missing = keys.stream().filter(key -> !held.contains(key)).sorted().toList();
        if (!missing.isEmpty()) {
            String shown = String.join(", ", missing.subList(0, Math.min(5, missing.size())));
            if (missing.size() > 5) {
                shown += " and " + (missing.size() - 5) + " more";
            }
            throw new ApiException(HttpStatus.FORBIDDEN, "PERMISSION_NOT_HELD",
                    "You can only give or take permissions you hold yourself. You do not hold " + shown + ".");
        }
    }

    /** The permission keys of each role. */
    public Map<UUID, Set<String>> permissionKeys(Collection<UUID> roleIds) {
        Map<UUID, Set<String>> keys = new HashMap<>();
        if (roleIds.isEmpty()) {
            return keys;
        }
        for (Object[] row : grants.findKeys(roleIds)) {
            keys.computeIfAbsent((UUID) row[0], ignored -> new HashSet<>()).add((String) row[1]);
        }
        return keys;
    }
}
