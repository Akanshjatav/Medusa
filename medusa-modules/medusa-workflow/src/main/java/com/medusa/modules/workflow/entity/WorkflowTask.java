package com.medusa.modules.workflow.entity;

import com.medusa.modules.workflow.domain.TaskStatus;
import com.medusa.modules.workflow.flow.AssigneeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/** One assignee's part in one step of an approval. */
@Entity
@Table(name = "workflow_tasks")
public class WorkflowTask {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(nullable = false, updatable = false)
    private UUID instanceId;

    @Column(nullable = false, updatable = false)
    private int stepIndex;

    @Column(nullable = false, updatable = false)
    private String stepKey;

    @Column(nullable = false, updatable = false)
    private String stepName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private AssigneeType assigneeType;

    @Column(nullable = false, updatable = false)
    private String assigneeValue;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TaskStatus status;

    private UUID decidedBy;
    private String comment;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    private Instant finishedAt;

    /** When the step's due time passes; null when it has none. */
    @Column(updatable = false)
    private Instant dueAt;

    /** The task made when the step was escalated. */
    @Column(nullable = false, updatable = false)
    private boolean escalation;

    @Version
    private long version;

    protected WorkflowTask() {
    }

    public WorkflowTask(UUID organizationId, UUID instanceId, int stepIndex, String stepKey, String stepName,
            AssigneeType assigneeType, String assigneeValue, Instant dueAt, boolean escalation, Instant now) {
        this.organizationId = organizationId;
        this.instanceId = instanceId;
        this.stepIndex = stepIndex;
        this.stepKey = stepKey;
        this.stepName = stepName;
        this.assigneeType = assigneeType;
        this.assigneeValue = assigneeValue;
        this.status = TaskStatus.OPEN;
        this.dueAt = escalation ? null : dueAt;
        this.escalation = escalation;
        this.createdAt = now;
    }

    /** Its due time passed and its step went to someone else. */
    public void escalated(Instant now) {
        if (status != TaskStatus.OPEN) {
            throw new IllegalStateException("Only an open task is escalated");
        }
        this.status = TaskStatus.ESCALATED;
        this.finishedAt = now;
    }

    public boolean isOverdue(Instant now) {
        return status == TaskStatus.OPEN && dueAt != null && !dueAt.isAfter(now);
    }

    public Instant getDueAt() {
        return dueAt;
    }

    public boolean isEscalation() {
        return escalation;
    }

    public void decide(TaskStatus decision, UUID by, String comment, Instant now) {
        if (status != TaskStatus.OPEN || (decision != TaskStatus.APPROVED && decision != TaskStatus.REJECTED)) {
            throw new IllegalStateException("Only an open task is decided, by approving or rejecting it");
        }
        this.status = decision;
        this.decidedBy = by;
        this.comment = comment;
        this.finishedAt = now;
    }

    public void close(Instant now) {
        if (status != TaskStatus.OPEN) {
            throw new IllegalStateException("Only an open task closes");
        }
        this.status = TaskStatus.CLOSED;
        this.finishedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public UUID getInstanceId() {
        return instanceId;
    }

    public int getStepIndex() {
        return stepIndex;
    }

    public String getStepKey() {
        return stepKey;
    }

    public String getStepName() {
        return stepName;
    }

    public AssigneeType getAssigneeType() {
        return assigneeType;
    }

    public String getAssigneeValue() {
        return assigneeValue;
    }

    public TaskStatus getStatus() {
        return status;
    }

    public UUID getDecidedBy() {
        return decidedBy;
    }

    public String getComment() {
        return comment;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }
}
