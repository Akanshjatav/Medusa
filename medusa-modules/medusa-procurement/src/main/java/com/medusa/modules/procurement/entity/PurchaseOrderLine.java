package com.medusa.modules.procurement.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/** One product ordered. Lines are replaced as a whole while the order is a draft. */
@Entity
@Table(name = "procurement_purchase_order_lines")
public class PurchaseOrderLine {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(nullable = false, updatable = false)
    private UUID purchaseOrderId;

    @Column(nullable = false, updatable = false)
    private short lineNumber;

    @Column(nullable = false, updatable = false)
    private UUID productId;

    @Column(nullable = false, updatable = false)
    private UUID unitId;

    @Column(nullable = false, updatable = false, precision = 19, scale = 4)
    private BigDecimal quantity;

    @Column(updatable = false, precision = 19, scale = 4)
    private BigDecimal unitPrice;

    /** Added up by goods receipts (Step 4). */
    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal receivedQuantity = BigDecimal.ZERO;

    @Column(updatable = false)
    private String note;

    protected PurchaseOrderLine() {
    }

    public PurchaseOrderLine(UUID organizationId, UUID purchaseOrderId, int lineNumber, UUID productId, UUID unitId,
            BigDecimal quantity, BigDecimal unitPrice, String note) {
        this.organizationId = organizationId;
        this.purchaseOrderId = purchaseOrderId;
        this.lineNumber = (short) lineNumber;
        this.productId = productId;
        this.unitId = unitId;
        this.quantity = quantity;
        this.unitPrice = unitPrice;
        this.note = note;
    }

    /** Adds a posted goods receipt's quantity, in this line's unit. */
    public void receive(BigDecimal quantity) {
        receivedQuantity = receivedQuantity.add(quantity);
    }

    public UUID getId() {
        return id;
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

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public BigDecimal getReceivedQuantity() {
        return receivedQuantity;
    }

    public String getNote() {
        return note;
    }
}
