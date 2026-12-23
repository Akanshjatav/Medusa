package com.medusa.core.users.repository;

import com.medusa.core.users.entity.UserRole;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface UserRoleRepository extends JpaRepository<UserRole, UUID> {

    @Query("select ur.role.code from UserRole ur where ur.user.id = :userId order by ur.role.code")
    List<String> findRoleCodes(UUID userId);

    /** Keys of every permission the user holds through any role. */
    @Query("""
            select distinct rp.permission.key
            from RolePermission rp
            join UserRole ur on ur.role = rp.role
            where ur.user.id = :userId
            """)
    Set<String> findPermissionKeys(UUID userId);

    /** Assignments of the given users, with their roles loaded. */
    @Query("select ur from UserRole ur join fetch ur.role where ur.user.id in :userIds order by ur.role.code")
    List<UserRole> findWithRoles(Collection<UUID> userIds);

    @Query("""
            select count(ur) from UserRole ur
            where ur.role.code = :roleCode and ur.role.organizationId is null and ur.user.active = true
            """)
    long countActiveUsers(String roleCode);

    /** Usernames of the organization's people who hold the role. */
    @Query("""
            select ur.user.username from UserRole ur, UserOrganization uo
            where uo.user = ur.user and uo.organization.id = :organizationId and ur.role.id = :roleId
            order by ur.user.username""")
    List<String> findHolders(UUID roleId, UUID organizationId);

    /** Role ID and how many of the organization's people hold it. */
    @Query("""
            select ur.role.id, count(ur) from UserRole ur, UserOrganization uo
            where uo.user = ur.user and uo.organization.id = :organizationId
            group by ur.role.id""")
    List<Object[]> countHolders(UUID organizationId);

    boolean existsByRoleId(UUID roleId);
}
