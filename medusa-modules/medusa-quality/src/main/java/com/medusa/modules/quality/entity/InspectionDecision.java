package com.medusa.modules.quality.entity;

import com.medusa.modules.quality.domain.DecisionAction;
import com.medusa.modules.quality.domain.Stage;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.UuidGenerator;

/** One decision on one line, kept for good. */
@Entity
@Immutable
@Table(name = "quality_inspection_decisions")
public class InspectionDecision {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    private UUID organizationId;
    private UUID inspectionId;
    private UUID lineId;

    @Enumerated(EnumType.STRING)
    @Column(name = "from_stage")
    private Stage from;

    @Enumerated(EnumType.STRING)
    private DecisionAction action;

    @Column(precision = 19, scale = 4)
    private BigDecimal quantity;

    private String note;
    private UUID stockDocumentId;
    private Instant decidedAt;
    private UUID decidedBy;

    protected InspectionDecision() {
    }

    public InspectionDecision(InspectionLine line, UUID organizationId, Stage from, DecisionAction action,
            BigDecimal quantity, String note, UUID stockDocumentId, UUID decidedBy, Instant decidedAt) {
        this.organizationId = organizationId;
        this.inspectionId = line.getInspectionId();
        this.lineId = line.getId();
        this.from = from;
        this.action = action;
        this.quantity = quantity;
        this.note = note;
        this.stockDocumentId = stockDocumentId;
        this.decidedBy = decidedBy;
        this.decidedAt = decidedAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getLineId() {
        return lineId;
    }

    public Stage getFrom() {
        return from;
    }

    public DecisionAction getAction() {
        return action;
    }

    public BigDecimal getQuantity() {
        return quantity;
    }

    public String getNote() {
        return note;
    }

    public UUID getStockDocumentId() {
        return stockDocumentId;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }

    public UUID getDecidedBy() {
        return decidedBy;
    }
}
