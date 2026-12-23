package com.medusa.modules.workflow.entity;

import com.medusa.modules.workflow.domain.HistoryEvent;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.UuidGenerator;

/** One thing that happened to an approval. Never changed; the database refuses it. */
@Entity
@Immutable
@Table(name = "workflow_history")
public class WorkflowHistoryEntry {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false)
    private UUID organizationId;

    @Column(nullable = false)
    private UUID instanceId;

    @Column(nullable = false)
    private int sequence;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private HistoryEvent event;

    private String stepKey;
    private UUID taskId;
    private UUID actorId;
    private String comment;

    @Column(nullable = false)
    private Instant createdAt;

    protected WorkflowHistoryEntry() {
    }

    public WorkflowHistoryEntry(UUID organizationId, UUID instanceId, int sequence, HistoryEvent event,
            String stepKey, UUID taskId, UUID actorId, String comment, Instant now) {
        this.organizationId = organizationId;
        this.instanceId = instanceId;
        this.sequence = sequence;
        this.event = event;
        this.stepKey = stepKey;
        this.taskId = taskId;
        this.actorId = actorId;
        this.comment = comment;
        this.createdAt = now;
    }

    public int getSequence() {
        return sequence;
    }

    public HistoryEvent getEvent() {
        return event;
    }

    public String getStepKey() {
        return stepKey;
    }

    public UUID getTaskId() {
        return taskId;
    }

    public UUID getActorId() {
        return actorId;
    }

    public String getComment() {
        return comment;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
