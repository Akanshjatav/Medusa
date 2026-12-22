package com.medusa.modules.procurement.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/** One product asked for. Lines are replaced as a whole while the requisition is a draft. */
@Entity
@Table(name = "procurement_requisition_lines")
public class RequisitionLine {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(nullable = false, updatable = false)
    private UUID requisitionId;

    @Column(nullable = false, updatable = false)
    private short lineNumber;

    @Column(nullable = false, updatable = false)
    private UUID productId;

    @Column(nullable = false, updatable = false)
    private UUID unitId;

    @Column(nullable = false, updatable = false, precision = 19, scale = 4)
    private BigDecimal quantity;

    @Column(updatable = false)
    private String note;

    protected RequisitionLine() {
    }

    public RequisitionLine(UUID organizationId, UUID requisitionId, int lineNumber, UUID productId, UUID unitId,
            BigDecimal quantity, String note) {
        this.organizationId = organizationId;
        this.requisitionId = requisitionId;
        this.lineNumber = (short) lineNumber;
        this.productId = productId;
        this.unitId = unitId;
        this.quantity = quantity;
        this.note = note;
    }

    public int getLineNumber() {
        return lineNumber;
    }

    public UUID getProductId() {
        return productId;
    }

    public UUID getUnitId() {
        return unitId;
    }

    public BigDecimal getQuantity() {
        return quantity;
    }

    public String getNote() {
        return note;
    }
}
