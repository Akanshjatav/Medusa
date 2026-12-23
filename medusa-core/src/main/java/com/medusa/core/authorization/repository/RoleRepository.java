package com.medusa.core.authorization.repository;

import com.medusa.core.authorization.entity.Role;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface RoleRepository extends JpaRepository<Role, UUID> {

    /** The built-in role with this code. */
    @Query("select r from Role r where r.code = :code and r.organizationId is null")
    Optional<Role> findByCode(String code);

    /** Holds the built-in role's row until the transaction ends, so that competing changes wait. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Role r where r.code = :code and r.organizationId is null")
    Optional<Role> lockByCode(String code);

    /** The built-in roles and the organization's own, by code. */
    @Query("""
            select r from Role r where r.organizationId is null or r.organizationId = :organizationId
            order by r.code""")
    List<Role> findAvailable(UUID organizationId);

    /** A role the organization can see: built in or its own. */
    @Query("""
            select r from Role r where r.id = :id
            and (r.organizationId is null or r.organizationId = :organizationId)""")
    Optional<Role> findAvailable(UUID id, UUID organizationId);

    /** Locks the roles, so that a role cannot be deleted while it is being given. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Role r where r.id in :ids order by r.id")
    List<Role> lockAllById(Collection<UUID> ids);

    /** Locks one of the organization's own roles. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Role r where r.id = :id and r.organizationId = :organizationId")
    Optional<Role> lockOwn(UUID id, UUID organizationId);

    /** Whether the code is taken by a built-in role or one of the organization's. */
    @Query("""
            select count(r) > 0 from Role r where r.code = :code
            and (r.organizationId is null or r.organizationId = :organizationId)""")
    boolean codeTaken(String code, UUID organizationId);
}
