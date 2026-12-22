package com.medusa.modules.procurement.entity;

import com.medusa.modules.procurement.domain.RequisitionStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;

/** A request to buy goods for a warehouse. The service checks every status change. */
@Entity
@Table(name = "procurement_requisitions")
public class Requisition {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(nullable = false, updatable = false)
    private String number;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private RequisitionStatus status;

    @Column(nullable = false)
    private UUID warehouseId;

    private LocalDate neededBy;
    private String note;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private Instant updatedAt;

    @Column(nullable = false, updatable = false)
    private UUID createdBy;

    private Instant submittedAt;
    private UUID submittedBy;
    private Instant decidedAt;
    private UUID decidedBy;
    private String decisionNote;
    private UUID purchaseOrderId;

    @Version
    private long version;

    protected Requisition() {
    }

    public Requisition(UUID organizationId, String number, UUID createdBy) {
        this.organizationId = organizationId;
        this.number = number;
        this.createdBy = createdBy;
        this.status = RequisitionStatus.DRAFT;
    }

    public void describe(UUID warehouseId, LocalDate neededBy, String note) {
        this.warehouseId = warehouseId;
        this.neededBy = neededBy;
        this.note = note;
    }

    public void submit(UUID by, Instant at) {
        status = RequisitionStatus.SUBMITTED;
        submittedBy = by;
        submittedAt = at;
        decidedBy = null;
        decidedAt = null;
        decisionNote = null;
    }

    public void decide(boolean approved, UUID by, Instant at, String note) {
        status = approved ? RequisitionStatus.APPROVED : RequisitionStatus.REJECTED;
        decidedBy = by;
        decidedAt = at;
        decisionNote = note;
    }

    public void reopen() {
        status = RequisitionStatus.DRAFT;
    }

    public void cancel() {
        status = RequisitionStatus.CANCELLED;
    }

    public void ordered(UUID purchaseOrderId) {
        status = RequisitionStatus.ORDERED;
        this.purchaseOrderId = purchaseOrderId;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public String getNumber() {
        return number;
    }

    public RequisitionStatus getStatus() {
        return status;
    }

    public UUID getWarehouseId() {
        return warehouseId;
    }

    public LocalDate getNeededBy() {
        return neededBy;
    }

    public String getNote() {
        return note;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public Instant getSubmittedAt() {
        return submittedAt;
    }

    public UUID getSubmittedBy() {
        return submittedBy;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }

    public UUID getDecidedBy() {
        return decidedBy;
    }

    public String getDecisionNote() {
        return decisionNote;
    }

    public UUID getPurchaseOrderId() {
        return purchaseOrderId;
    }
}
