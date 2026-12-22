package com.medusa.modules.procurement.entity;

import com.medusa.modules.procurement.domain.GoodsReceiptStatus;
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

/** Goods delivered for one purchase order, into the order's warehouse. */
@Entity
@Table(name = "procurement_goods_receipts")
public class GoodsReceipt {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(nullable = false, updatable = false)
    private String number;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private GoodsReceiptStatus status;

    @Column(nullable = false, updatable = false)
    private UUID purchaseOrderId;

    @Column(nullable = false, updatable = false)
    private UUID warehouseId;

    private String deliveryNote;
    private String note;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private Instant updatedAt;

    @Column(nullable = false, updatable = false)
    private UUID createdBy;

    private Instant postedAt;
    private UUID postedBy;
    private LocalDate postingDate;
    private UUID stockDocumentId;

    @Version
    private long version;

    protected GoodsReceipt() {
    }

    public GoodsReceipt(UUID organizationId, String number, UUID purchaseOrderId, UUID warehouseId, UUID createdBy) {
        this.organizationId = organizationId;
        this.number = number;
        this.purchaseOrderId = purchaseOrderId;
        this.warehouseId = warehouseId;
        this.createdBy = createdBy;
        this.status = GoodsReceiptStatus.DRAFT;
    }

    public void describe(String deliveryNote, String note) {
        this.deliveryNote = deliveryNote;
        this.note = note;
    }

    public void post(UUID by, Instant at, LocalDate postingDate, UUID stockDocumentId) {
        status = GoodsReceiptStatus.POSTED;
        postedBy = by;
        postedAt = at;
        this.postingDate = postingDate;
        this.stockDocumentId = stockDocumentId;
    }

    public void cancel() {
        status = GoodsReceiptStatus.CANCELLED;
    }

    public UUID getId() {
        return id;
    }

    public String getNumber() {
        return number;
    }

    public GoodsReceiptStatus getStatus() {
        return status;
    }

    public UUID getPurchaseOrderId() {
        return purchaseOrderId;
    }

    public UUID getWarehouseId() {
        return warehouseId;
    }

    public String getDeliveryNote() {
        return deliveryNote;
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

    public Instant getPostedAt() {
        return postedAt;
    }

    public UUID getPostedBy() {
        return postedBy;
    }

    public LocalDate getPostingDate() {
        return postingDate;
    }

    public UUID getStockDocumentId() {
        return stockDocumentId;
    }
}
