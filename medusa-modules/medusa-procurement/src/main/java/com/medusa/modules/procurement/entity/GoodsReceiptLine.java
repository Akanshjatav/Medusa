package com.medusa.modules.procurement.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/** A quantity of one order line, in the order line's unit. Replaced as a whole while a draft. */
@Entity
@Table(name = "procurement_goods_receipt_lines")
public class GoodsReceiptLine {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(nullable = false, updatable = false)
    private UUID goodsReceiptId;

    @Column(nullable = false, updatable = false)
    private short lineNumber;

    @Column(nullable = false, updatable = false)
    private UUID purchaseOrderLineId;

    @Column(nullable = false, updatable = false)
    private UUID productId;

    @Column(nullable = false, updatable = false)
    private UUID unitId;

    @Column(nullable = false, updatable = false, precision = 19, scale = 4)
    private BigDecimal quantity;

    protected GoodsReceiptLine() {
    }

    public GoodsReceiptLine(UUID organizationId, UUID goodsReceiptId, int lineNumber, PurchaseOrderLine orderLine,
            BigDecimal quantity) {
        this.organizationId = organizationId;
        this.goodsReceiptId = goodsReceiptId;
        this.lineNumber = (short) lineNumber;
        this.purchaseOrderLineId = orderLine.getId();
        this.productId = orderLine.getProductId();
        this.unitId = orderLine.getUnitId();
        this.quantity = quantity;
    }

    public int getLineNumber() {
        return lineNumber;
    }

    public UUID getId() {
        return id;
    }

    public UUID getPurchaseOrderLineId() {
        return purchaseOrderLineId;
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
}
