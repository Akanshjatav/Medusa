package com.medusa.core.users.repository;

import com.medusa.core.users.entity.User;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface UserRepository extends JpaRepository<User, UUID> {

    /** Expects a username already passed through {@link User#normalize}. */
    Optional<User> findByUsername(String username);

    boolean existsByUsername(String username);

    /** Locks the row, so that failed logins counted at the same time all count. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> lockById(UUID id);

    boolean existsByEmail(String email);

    /** {@code pattern} is a lower-case LIKE pattern with backslash as escape character. */
    @Query("""
            select u from User u
            where exists (
                select 1 from UserOrganization uo
                where uo.user = u and uo.organization.id = :organizationId)
            and (lower(u.username) like :pattern escape '\\' or lower(u.email) like :pattern escape '\\')
            """)
    Page<User> findMembers(UUID organizationId, String pattern, Pageable pageable);

    /** Empty when the user does not exist or belongs to another organization. */
    @Query("""
            select u from User u
            where u.id = :userId and exists (
                select 1 from UserOrganization uo
                where uo.user = u and uo.organization.id = :organizationId)
            """)
    Optional<User> findMember(UUID userId, UUID organizationId);
}
