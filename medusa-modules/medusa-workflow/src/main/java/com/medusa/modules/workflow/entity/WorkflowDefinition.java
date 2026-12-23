package com.medusa.modules.workflow.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/** The approval flow of one kind of record in one organization. Its steps live in its versions. */
@Entity
@Table(name = "workflow_definitions")
public class WorkflowDefinition {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(nullable = false, updatable = false)
    private String key;

    @Column(nullable = false)
    private String name;

    private String description;

    @Column(nullable = false, updatable = false)
    private String subjectType;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false, updatable = false)
    private UUID createdBy;

    @Column(nullable = false)
    private Instant updatedAt;

    @Column(nullable = false)
    private UUID updatedBy;

    @Version
    private long version;

    protected WorkflowDefinition() {
    }

    public WorkflowDefinition(UUID organizationId, String key, String name, String description, String subjectType,
            UUID createdBy, Instant now) {
        this.organizationId = organizationId;
        this.key = key;
        this.name = name;
        this.description = description;
        this.subjectType = subjectType;
        this.createdBy = createdBy;
        this.createdAt = now;
        this.updatedBy = createdBy;
        this.updatedAt = now;
    }

    public void rename(String name, String description, UUID by, Instant now) {
        this.name = name;
        this.description = description;
        touched(by, now);
    }

    public void touched(UUID by, Instant now) {
        this.updatedBy = by;
        this.updatedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public String getKey() {
        return key;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public String getSubjectType() {
        return subjectType;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public long getVersion() {
        return version;
    }
}
