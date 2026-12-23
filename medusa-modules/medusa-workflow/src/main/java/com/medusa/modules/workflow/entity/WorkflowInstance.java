package com.medusa.modules.workflow.entity;

import com.medusa.modules.workflow.api.ApprovalStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.ColumnTransformer;
import org.hibernate.annotations.UuidGenerator;

/**
 * One approval of one record, on the flow version that was published when it started. The record's
 * facts are kept as they were then, so the flow decides on what was asked for.
 */
@Entity
@Table(name = "workflow_instances")
public class WorkflowInstance {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(nullable = false, updatable = false)
    private UUID definitionId;

    @Column(nullable = false, updatable = false)
    private UUID versionId;

    @Column(nullable = false, updatable = false)
    private String subjectType;

    @Column(nullable = false, updatable = false)
    private UUID subjectId;

    @Column(updatable = false)
    private String reference;

    @Convert(converter = FactsConverter.class)
    @ColumnTransformer(write = "cast(? as jsonb)")
    @Column(nullable = false, updatable = false, columnDefinition = "jsonb")
    private Map<String, Object> facts = new LinkedHashMap<>();

    @Column(nullable = false, updatable = false)
    private int round;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ApprovalStatus status;

    @Column(nullable = false, updatable = false)
    private Instant startedAt;

    @Column(nullable = false, updatable = false)
    private UUID startedBy;

    private Instant finishedAt;

    /** The position of the step waiting for decisions; null when finished. */
    private Integer currentStep;

    @Version
    private long version;

    protected WorkflowInstance() {
    }

    public WorkflowInstance(UUID organizationId, UUID definitionId, UUID versionId, String subjectType,
            UUID subjectId, String reference, Map<String, Object> facts, int round, Integer firstStep, UUID startedBy,
            Instant now) {
        this.organizationId = organizationId;
        this.definitionId = definitionId;
        this.versionId = versionId;
        this.subjectType = subjectType;
        this.subjectId = subjectId;
        this.reference = reference;
        this.facts = new LinkedHashMap<>(facts);
        this.round = round;
        this.startedBy = startedBy;
        this.startedAt = now;
        if (firstStep == null) {
            this.status = ApprovalStatus.APPROVED;
            this.finishedAt = now;
        } else {
            this.status = ApprovalStatus.RUNNING;
            this.currentStep = firstStep;
        }
    }

    public void moveTo(int step) {
        running();
        this.currentStep = step;
    }

    /** Ends the approval approved, rejected or cancelled. */
    public void finish(ApprovalStatus outcome, Instant now) {
        running();
        if (outcome == ApprovalStatus.RUNNING) {
            throw new IllegalArgumentException("An approval finishes approved, rejected or cancelled");
        }
        this.status = outcome;
        this.currentStep = null;
        this.finishedAt = now;
    }

    private void running() {
        if (status != ApprovalStatus.RUNNING) {
            throw new IllegalStateException("The approval is finished");
        }
    }

    public Integer getCurrentStep() {
        return currentStep;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public UUID getDefinitionId() {
        return definitionId;
    }

    public UUID getVersionId() {
        return versionId;
    }

    public String getSubjectType() {
        return subjectType;
    }

    public UUID getSubjectId() {
        return subjectId;
    }

    public String getReference() {
        return reference;
    }

    public Map<String, Object> getFacts() {
        return Map.copyOf(facts);
    }

    public int getRound() {
        return round;
    }

    public ApprovalStatus getStatus() {
        return status;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public UUID getStartedBy() {
        return startedBy;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }
}
