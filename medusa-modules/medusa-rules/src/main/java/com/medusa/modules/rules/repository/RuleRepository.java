package com.medusa.modules.rules.repository;

import com.medusa.modules.rules.entity.Rule;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Offers only queries that name an organization. */
public interface RuleRepository extends Repository<Rule, UUID> {

    Rule saveAndFlush(Rule rule);

    void delete(Rule rule);

    Optional<Rule> findByIdAndOrganizationId(UUID id, UUID organizationId);

    Optional<Rule> findByOrganizationIdAndKey(UUID organizationId, String key);

    List<Rule> findByOrganizationIdOrderByPointAscPriorityAscKeyAsc(UUID organizationId);

    List<Rule> findByOrganizationIdAndPointAndActiveTrue(UUID organizationId, String point);

    boolean existsByOrganizationIdAndKey(UUID organizationId, String key);

    boolean existsByOrganizationIdAndPointAndPriorityAndActiveTrueAndIdNot(UUID organizationId, String point,
            int priority, UUID id);

    List<Rule> findByOrganizationIdAndPointAndActiveTrueOrderByPriorityAscKeyAsc(UUID organizationId, String point);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Rule r where r.id = :id and r.organizationId = :organizationId")
    Optional<Rule> lockByIdAndOrganizationId(@Param("id") UUID id, @Param("organizationId") UUID organizationId);

    @Query("""
            select r from Rule r
            where r.organizationId = :organizationId
              and (:point is null or r.point = :point)
              and (:active is null or r.active = :active)""")
    Page<Rule> search(@Param("organizationId") UUID organizationId, @Param("point") String point,
            @Param("active") Boolean active, Pageable pageable);
}
