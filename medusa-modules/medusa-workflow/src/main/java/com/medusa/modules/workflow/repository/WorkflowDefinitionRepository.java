package com.medusa.modules.workflow.repository;

import com.medusa.modules.workflow.entity.WorkflowDefinition;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Offers only queries that name an organization. */
public interface WorkflowDefinitionRepository extends Repository<WorkflowDefinition, UUID> {

    WorkflowDefinition saveAndFlush(WorkflowDefinition definition);

    void delete(WorkflowDefinition definition);

    Optional<WorkflowDefinition> findByIdAndOrganizationId(UUID id, UUID organizationId);

    Optional<WorkflowDefinition> findByOrganizationIdAndSubjectType(UUID organizationId, String subjectType);

    Optional<WorkflowDefinition> findByOrganizationIdAndKey(UUID organizationId, String key);

    java.util.List<WorkflowDefinition> findByOrganizationIdOrderByKey(UUID organizationId);

    boolean existsByOrganizationIdAndKey(UUID organizationId, String key);

    boolean existsByOrganizationIdAndSubjectType(UUID organizationId, String subjectType);

    /** Locks the flow until the transaction ends, so its versions change one save at a time. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from WorkflowDefinition d where d.id = :id and d.organizationId = :organizationId")
    Optional<WorkflowDefinition> lockByIdAndOrganizationId(@Param("id") UUID id,
            @Param("organizationId") UUID organizationId);

    @Query("""
            select d from WorkflowDefinition d
            where d.organizationId = :organizationId
              and (:subjectType is null or d.subjectType = :subjectType)""")
    Page<WorkflowDefinition> search(@Param("organizationId") UUID organizationId,
            @Param("subjectType") String subjectType, Pageable pageable);
}
