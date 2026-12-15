package com.medusa.core.authorization.repository;

import com.medusa.core.authorization.entity.Permission;
import com.medusa.core.authorization.entity.Role;
import com.medusa.core.authorization.entity.RolePermission;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RolePermissionRepository extends JpaRepository<RolePermission, UUID> {

    boolean existsByRoleAndPermission(Role role, Permission permission);
}
