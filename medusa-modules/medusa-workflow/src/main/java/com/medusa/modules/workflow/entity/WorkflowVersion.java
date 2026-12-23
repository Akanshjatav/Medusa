package com.medusa.modules.workflow.entity;

import com.medusa.modules.workflow.domain.VersionStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.ColumnTransformer;
import org.hibernate.annotations.UuidGenerator;

/**
 * One numbered version of a flow's steps. Only a draft changes; the database refuses any change to
 * a published version's steps (decision 49).
 */
@Entity
@Table(name = "workflow_definition_versions")
public class WorkflowVersion {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(nullable = false, updatable = false)
    private UUID definitionId;

    @Column(nullable = false, updatable = false)
    private int number;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private VersionStatus status;

    /** The steps as JSON, in the form {@code FlowValidator} returns. */
    @ColumnTransformer(write = "cast(? as jsonb)")
    @Column(nullable = false, columnDefinition = "jsonb")
    private String steps;

    /** 1 when made, and one more at each save of the draft. Saves are made under the flow's lock. */
    @Column(nullable = false)
    private int revision;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false, updatable = false)
    private UUID createdBy;

    @Column(nullable = false)
    private Instant updatedAt;

    private Instant publishedAt;
    private UUID publishedBy;
    private Instant retiredAt;

    protected WorkflowVersion() {
    }

    public WorkflowVersion(UUID organizationId, UUID definitionId, int number, String steps, UUID createdBy,
            Instant now) {
        this.organizationId = organizationId;
        this.definitionId = definitionId;
        this.number = number;
        this.status = VersionStatus.DRAFT;
        this.steps = steps;
        this.revision = 1;
        this.createdBy = createdBy;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void change(String steps, Instant now) {
        if (status != VersionStatus.DRAFT) {
            throw new IllegalStateException("Only a draft changes");
        }
        this.steps = steps;
        this.revision++;
        this.updatedAt = now;
    }

    public void publish(UUID by, Instant now) {
        if (status != VersionStatus.DRAFT) {
            throw new IllegalStateException("Only a draft is published");
        }
        this.status = VersionStatus.PUBLISHED;
        this.publishedBy = by;
        this.publishedAt = now;
    }

    public void retire(Instant now) {
        if (status != VersionStatus.PUBLISHED) {
            throw new IllegalStateException("Only the published version is retired");
        }
        this.status = VersionStatus.RETIRED;
        this.retiredAt = now;
    }

    public UUID getId() {
        return id;
    }

    public UUID getDefinitionId() {
        return definitionId;
    }

    public int getNumber() {
        return number;
    }

    public VersionStatus getStatus() {
        return status;
    }

    public String getSteps() {
        return steps;
    }

    public int getRevision() {
        return revision;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getPublishedAt() {
        return publishedAt;
    }

    public UUID getPublishedBy() {
        return publishedBy;
    }

    public Instant getRetiredAt() {
        return retiredAt;
    }
}
