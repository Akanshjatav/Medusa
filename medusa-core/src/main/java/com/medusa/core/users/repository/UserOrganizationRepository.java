package com.medusa.core.users.repository;

import com.medusa.core.organizations.entity.Organization;
import com.medusa.core.users.entity.UserOrganization;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface UserOrganizationRepository extends JpaRepository<UserOrganization, UUID> {

    /** Oldest membership first. V1 has no organization switching, so the first one is used. */
    @Query("""
            select uo.organization
            from UserOrganization uo
            where uo.user.id = :userId and uo.organization.active = true
            order by uo.createdAt, uo.id
            """)
    List<Organization> findActiveOrganizations(UUID userId);
}
