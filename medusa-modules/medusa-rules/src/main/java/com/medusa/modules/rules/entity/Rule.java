package com.medusa.modules.rules.entity;

import com.medusa.modules.rules.api.RuleActionType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.ColumnTransformer;
import org.hibernate.annotations.UuidGenerator;

/** One business rule. Only a switched-off rule changes (decision 53). */
@Entity
@Table(name = "rules_rules")
public class Rule {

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
    private String point;

    @Column(nullable = false)
    private int priority;

    @Column(nullable = false)
    private boolean active;

    /** The condition as JSON in its fixed form; null when the rule always matches. */
    @ColumnTransformer(write = "cast(? as jsonb)")
    @Column(columnDefinition = "jsonb")
    private String condition;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private RuleActionType action;

    private String role;

    @Column(nullable = false)
    private String message;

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

    protected Rule() {
    }

    public Rule(UUID organizationId, String key, String point, UUID by, Instant now) {
        this.organizationId = organizationId;
        this.key = key;
        this.point = point;
        this.active = false;
        this.createdBy = by;
        this.createdAt = now;
        this.updatedBy = by;
        this.updatedAt = now;
    }

    public void describe(String name, String description, int priority, String condition, RuleActionType action,
            String role, String message, UUID by, Instant now) {
        if (active) {
            throw new IllegalStateException("Only a switched-off rule changes");
        }
        this.name = name;
        this.description = description;
        this.priority = priority;
        this.condition = condition;
        this.action = action;
        this.role = role;
        this.message = message;
        touched(by, now);
    }

    public void switchTo(boolean active, UUID by, Instant now) {
        this.active = active;
        touched(by, now);
    }

    private void touched(UUID by, Instant now) {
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

    public String getPoint() {
        return point;
    }

    public int getPriority() {
        return priority;
    }

    public boolean isActive() {
        return active;
    }

    public String getCondition() {
        return condition;
    }

    public RuleActionType getAction() {
        return action;
    }

    public String getRole() {
        return role;
    }

    public String getMessage() {
        return message;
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
