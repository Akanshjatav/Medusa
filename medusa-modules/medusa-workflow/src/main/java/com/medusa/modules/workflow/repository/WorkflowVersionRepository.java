package com.medusa.modules.workflow.repository;

import com.medusa.modules.workflow.domain.VersionStatus;
import com.medusa.modules.workflow.entity.WorkflowVersion;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Reached only through a definition the caller's organization owns. */
public interface WorkflowVersionRepository extends Repository<WorkflowVersion, UUID> {

    WorkflowVersion saveAndFlush(WorkflowVersion version);

    void delete(WorkflowVersion version);

    List<WorkflowVersion> findByDefinitionIdOrderByNumberDesc(UUID definitionId);

    List<WorkflowVersion> findByDefinitionIdInAndStatusIn(Collection<UUID> definitionIds,
            Collection<VersionStatus> statuses);

    Optional<WorkflowVersion> findByDefinitionIdAndNumber(UUID definitionId, int number);

    Optional<WorkflowVersion> findByDefinitionIdAndStatus(UUID definitionId, VersionStatus status);

    Optional<WorkflowVersion> findById(UUID id);

    @Query("select coalesce(max(v.number), 0) from WorkflowVersion v where v.definitionId = :definitionId")
    int lastNumber(@Param("definitionId") UUID definitionId);

    boolean existsByDefinitionIdAndStatusNot(UUID definitionId, VersionStatus status);
}
