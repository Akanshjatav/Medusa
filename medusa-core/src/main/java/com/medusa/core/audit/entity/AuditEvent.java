package com.medusa.core.audit.entity;

import com.medusa.core.common.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "audit_events")
public class AuditEvent extends BaseEntity {

    @Column(nullable = false, updatable = false)
    private String instanceId;

    @Column(updatable = false)
    private UUID actorId;

    @Column(updatable = false)
    private UUID organizationId;

    @Column(nullable = false, updatable = false)
    private String action;

    @Column(updatable = false)
    private String target;

    @Column(updatable = false)
    private String detail;

    @Column(updatable = false)
    private String correlationId;

    protected AuditEvent() {
    }

    public AuditEvent(
            String instanceId,
            UUID actorId,
            UUID organizationId,
            String action,
            String target,
            String detail,
            String correlationId) {
        this.instanceId = instanceId;
        this.actorId = actorId;
        this.organizationId = organizationId;
        this.action = action;
        this.target = target;
        this.detail = detail;
        this.correlationId = correlationId;
    }
}
