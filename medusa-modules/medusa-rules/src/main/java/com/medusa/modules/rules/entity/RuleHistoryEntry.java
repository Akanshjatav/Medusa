package com.medusa.modules.rules.entity;

import com.medusa.modules.rules.domain.RuleEvent;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.ColumnTransformer;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.UuidGenerator;

/** One thing that happened to a rule, with the rule as it was then. Never changed. */
@Entity
@Immutable
@Table(name = "rules_rule_history")
public class RuleHistoryEntry {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false)
    private UUID organizationId;

    @Column(nullable = false)
    private UUID ruleId;

    @Column(nullable = false)
    private String ruleKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private RuleEvent event;

    @ColumnTransformer(write = "cast(? as jsonb)")
    @Column(nullable = false, columnDefinition = "jsonb")
    private String snapshot;

    @Column(nullable = false)
    private UUID actorId;

    @Column(nullable = false)
    private Instant createdAt;

    protected RuleHistoryEntry() {
    }

    public RuleHistoryEntry(UUID organizationId, UUID ruleId, String ruleKey, RuleEvent event, String snapshot,
            UUID actorId, Instant now) {
        this.organizationId = organizationId;
        this.ruleId = ruleId;
        this.ruleKey = ruleKey;
        this.event = event;
        this.snapshot = snapshot;
        this.actorId = actorId;
        this.createdAt = now;
    }

    public RuleEvent getEvent() {
        return event;
    }

    public String getSnapshot() {
        return snapshot;
    }

    public UUID getActorId() {
        return actorId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
