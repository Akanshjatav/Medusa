package com.medusa.modules.quality.entity;

import com.medusa.modules.quality.domain.RecallResolution;
import com.medusa.modules.quality.domain.RecallStatus;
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
import org.hibernate.annotations.UuidGenerator;

/** A product called back: its stock blocked, and the customers who received it in a date range. */
@Entity
@Table(name = "quality_recalls")
public class Recall {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(nullable = false, updatable = false)
    private String number;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private RecallStatus status;

    @Column(nullable = false, updatable = false)
    private UUID productId;

    @Column(nullable = false, updatable = false)
    private LocalDate dispatchedFrom;

    @Column(nullable = false, updatable = false)
    private LocalDate dispatchedTo;

    @Column(nullable = false, updatable = false)
    private String reason;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false, updatable = false)
    private UUID createdBy;

    private Instant closedAt;
    private UUID closedBy;

    @Enumerated(EnumType.STRING)
    private RecallResolution resolution;

    private String closingNote;

    @Version
    private long version;

    protected Recall() {
    }

    public Recall(UUID organizationId, String number, UUID productId, LocalDate dispatchedFrom, LocalDate dispatchedTo,
            String reason, UUID createdBy, Instant now) {
        this.organizationId = organizationId;
        this.number = number;
        this.status = RecallStatus.OPEN;
        this.productId = productId;
        this.dispatchedFrom = dispatchedFrom;
        this.dispatchedTo = dispatchedTo;
        this.reason = reason;
        this.createdBy = createdBy;
        this.createdAt = now;
    }

    public void close(RecallResolution resolution, String note, UUID by, Instant now) {
        this.status = RecallStatus.CLOSED;
        this.resolution = resolution;
        this.closingNote = note;
        this.closedBy = by;
        this.closedAt = now;
    }

    public String holder(UUID warehouseId) {
        return "quality.recall:" + id + ":" + warehouseId;
    }

    public UUID getId() {
        return id;
    }

    public String getNumber() {
        return number;
    }

    public RecallStatus getStatus() {
        return status;
    }

    public UUID getProductId() {
        return productId;
    }

    public LocalDate getDispatchedFrom() {
        return dispatchedFrom;
    }

    public LocalDate getDispatchedTo() {
        return dispatchedTo;
    }

    public String getReason() {
        return reason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public Instant getClosedAt() {
        return closedAt;
    }

    public UUID getClosedBy() {
        return closedBy;
    }

    public RecallResolution getResolution() {
        return resolution;
    }

    public String getClosingNote() {
        return closingNote;
    }

    public long getVersion() {
        return version;
    }
}
