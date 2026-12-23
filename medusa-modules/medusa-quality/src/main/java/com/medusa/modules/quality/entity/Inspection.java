package com.medusa.modules.quality.entity;

import com.medusa.modules.quality.domain.InspectionStatus;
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

/** Goods from one source document, held in one warehouse until decided. Lines are in {@link InspectionLine}. */
@Entity
@Table(name = "quality_inspections")
public class Inspection {

    /** The source of an inspection made for a posted customer return. */
    public static final String CUSTOMER_RETURN = "sales.return";

    /** The source of an inspection made for a posted goods receipt. */
    public static final String GOODS_RECEIPT = "procurement.goods-receipt";

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(nullable = false, updatable = false)
    private String number;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private InspectionStatus status;

    @Column(nullable = false, updatable = false)
    private String source;

    @Column(nullable = false, updatable = false)
    private UUID sourceId;

    @Column(nullable = false, updatable = false)
    private String sourceReference;

    @Column(updatable = false)
    private String sourceNote;

    @Column(nullable = false, updatable = false)
    private UUID warehouseId;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    @Column(nullable = false, updatable = false)
    private UUID createdBy;

    private Instant finishedAt;

    @Version
    private long version;

    protected Inspection() {
    }

    public Inspection(UUID organizationId, String number, String source, UUID sourceId, String sourceReference,
            String sourceNote, UUID warehouseId, UUID createdBy, Instant now) {
        this.organizationId = organizationId;
        this.number = number;
        this.status = InspectionStatus.OPEN;
        this.source = source;
        this.sourceId = sourceId;
        this.sourceReference = sourceReference;
        this.sourceNote = sourceNote;
        this.warehouseId = warehouseId;
        this.createdBy = createdBy;
        this.createdAt = now;
        this.updatedAt = now;
    }

    /** Sets the status from what is still waiting and blocked. */
    public void settle(boolean waiting, boolean blocked, Instant now) {
        InspectionStatus next = waiting ? InspectionStatus.OPEN
                : blocked ? InspectionStatus.BLOCKED : InspectionStatus.DONE;
        finishedAt = next == InspectionStatus.DONE ? (finishedAt == null ? now : finishedAt) : null;
        status = next;
        updatedAt = now;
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

    public InspectionStatus getStatus() {
        return status;
    }

    public String getSource() {
        return source;
    }

    public UUID getSourceId() {
        return sourceId;
    }

    public String getSourceReference() {
        return sourceReference;
    }

    public String getSourceNote() {
        return sourceNote;
    }

    public UUID getWarehouseId() {
        return warehouseId;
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

    public Instant getFinishedAt() {
        return finishedAt;
    }

    public long getVersion() {
        return version;
    }
}
