package com.medusa.modules.workflow.repository;

import com.medusa.modules.workflow.entity.WorkflowHistoryEntry;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Adds and reads; nothing else. */
public interface WorkflowHistoryRepository extends Repository<WorkflowHistoryEntry, UUID> {

    WorkflowHistoryEntry saveAndFlush(WorkflowHistoryEntry entry);

    List<WorkflowHistoryEntry> findByInstanceIdOrderBySequence(UUID instanceId);

    @Query("select coalesce(max(h.sequence), 0) from WorkflowHistoryEntry h where h.instanceId = :instanceId")
    int lastSequence(@Param("instanceId") UUID instanceId);
}
