package com.medusa.core.authorization.repository;

import com.medusa.core.authorization.entity.Permission;
import com.medusa.core.authorization.entity.Role;
import com.medusa.core.authorization.entity.RolePermission;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface RolePermissionRepository extends JpaRepository<RolePermission, UUID> {

    boolean existsByRoleAndPermission(Role role, Permission permission);

    @Query("select rp from RolePermission rp join fetch rp.permission where rp.role = :role")
    List<RolePermission> findByRole(Role role);

    /** Role ID and permission key of every grant of the roles. */
    @Query("select rp.role.id, rp.permission.key from RolePermission rp where rp.role.id in :roleIds")
    List<Object[]> findKeys(Collection<UUID> roleIds);
}
