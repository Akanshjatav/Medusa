package com.medusa.modules.workflow.repository;

import com.medusa.modules.workflow.api.ApprovalStatus;
import com.medusa.modules.workflow.entity.WorkflowInstance;
import jakarta.persistence.LockModeType;
import java.util.Collection;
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
public interface WorkflowInstanceRepository extends Repository<WorkflowInstance, UUID> {

    WorkflowInstance saveAndFlush(WorkflowInstance instance);

    Optional<WorkflowInstance> findByIdAndOrganizationId(UUID id, UUID organizationId);

    List<WorkflowInstance> findByIdIn(Collection<UUID> ids);

    /** Locks the approval until the transaction ends, so its decisions are made one at a time. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from WorkflowInstance i where i.id = :id and i.organizationId = :organizationId")
    Optional<WorkflowInstance> lockByIdAndOrganizationId(@Param("id") UUID id,
            @Param("organizationId") UUID organizationId);

    Optional<WorkflowInstance> findFirstByOrganizationIdAndSubjectTypeAndSubjectIdOrderByRoundDesc(
            UUID organizationId, String subjectType, UUID subjectId);

    boolean existsByDefinitionId(UUID definitionId);

    /** The record's running approval, read without loading it, so it is loaded only once locked. */
    @Query("""
            select i.id from WorkflowInstance i
            where i.organizationId = :organizationId and i.subjectType = :subjectType and i.subjectId = :subjectId
              and i.status = com.medusa.modules.workflow.api.ApprovalStatus.RUNNING""")
    Optional<UUID> runningId(@Param("organizationId") UUID organizationId, @Param("subjectType") String subjectType,
            @Param("subjectId") UUID subjectId);

    @Query("""
            select i from WorkflowInstance i
            where i.organizationId = :organizationId
              and (:subjectType is null or i.subjectType = :subjectType)
              and (:subjectId is null or i.subjectId = :subjectId)
              and (:status is null or i.status = :status)""")
    Page<WorkflowInstance> search(@Param("organizationId") UUID organizationId,
            @Param("subjectType") String subjectType, @Param("subjectId") UUID subjectId,
            @Param("status") ApprovalStatus status, Pageable pageable);
}
