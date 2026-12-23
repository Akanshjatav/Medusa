package com.medusa.modules.workflow.repository;

import com.medusa.modules.workflow.domain.TaskStatus;
import com.medusa.modules.workflow.entity.WorkflowTask;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Offers only queries that name an organization or an approval found through one. */
public interface WorkflowTaskRepository extends Repository<WorkflowTask, UUID> {

    WorkflowTask saveAndFlush(WorkflowTask task);

    Optional<WorkflowTask> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /** The task's approval, read without loading the task, so the task is read only after the approval is locked. */
    @Query("select t.instanceId from WorkflowTask t where t.id = :id and t.organizationId = :organizationId")
    Optional<UUID> instanceOf(@Param("id") UUID id, @Param("organizationId") UUID organizationId);

    List<WorkflowTask> findByInstanceIdOrderByStepIndexAscCreatedAtAscIdAsc(UUID instanceId);

    List<WorkflowTask> findByInstanceIdAndStatus(UUID instanceId, TaskStatus status);

    List<WorkflowTask> findByInstanceIdAndStepIndex(UUID instanceId, int stepIndex);

    boolean existsByInstanceIdAndStepIndexAndDecidedByAndEscalationFalse(UUID instanceId, int stepIndex,
            UUID decidedBy);

    /** Approvals with a task whose due time has passed, oldest first. */
    @Query("""
            select t.instanceId, t.organizationId, min(t.dueAt) from WorkflowTask t
            where t.status = com.medusa.modules.workflow.domain.TaskStatus.OPEN and t.dueAt <= :now
            group by t.instanceId, t.organizationId order by min(t.dueAt)""")
    List<Object[]> overdue(@Param("now") java.time.Instant now, Pageable pageable);

    /**
     * Open tasks the user can decide: named to them or to one of their roles, in approvals they did
     * not start, in steps where they decided nothing yet.
     */
    @Query(value = """
            select t from WorkflowTask t, WorkflowInstance i
            where i.id = t.instanceId and t.organizationId = :organizationId
              and t.status = com.medusa.modules.workflow.domain.TaskStatus.OPEN and i.startedBy <> :userId
              and ((t.assigneeType = com.medusa.modules.workflow.flow.AssigneeType.USER and t.assigneeValue = :username)
                or (t.assigneeType = com.medusa.modules.workflow.flow.AssigneeType.ROLE and t.assigneeValue in :roles))
              and (t.escalation = true or not exists (select d.id from WorkflowTask d
                  where d.instanceId = t.instanceId and d.stepIndex = t.stepIndex and d.decidedBy = :userId
                    and d.escalation = false))""",
            countQuery = """
            select count(t) from WorkflowTask t, WorkflowInstance i
            where i.id = t.instanceId and t.organizationId = :organizationId
              and t.status = com.medusa.modules.workflow.domain.TaskStatus.OPEN and i.startedBy <> :userId
              and ((t.assigneeType = com.medusa.modules.workflow.flow.AssigneeType.USER and t.assigneeValue = :username)
                or (t.assigneeType = com.medusa.modules.workflow.flow.AssigneeType.ROLE and t.assigneeValue in :roles))
              and (t.escalation = true or not exists (select d.id from WorkflowTask d
                  where d.instanceId = t.instanceId and d.stepIndex = t.stepIndex and d.decidedBy = :userId
                    and d.escalation = false))""")
    Page<WorkflowTask> open(@Param("organizationId") UUID organizationId, @Param("userId") UUID userId,
            @Param("username") String username, @Param("roles") Collection<String> roles, Pageable pageable);

    Page<WorkflowTask> findByOrganizationIdAndDecidedBy(UUID organizationId, UUID decidedBy, Pageable pageable);
}
