package com.medusa.modules.inventory.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.UuidGenerator;

/**
 * One entry of the stock ledger: a signed change of on-hand stock in the product's base unit,
 * written when its document line is posted. Never changed or deleted; the database refuses both.
 */
@Entity
@Immutable
@Table(name = "inventory_stock_movements")
public class StockMovement {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false)
    private UUID organizationId;

    @Column(nullable = false)
    private UUID documentId;

    @Column(nullable = false)
    private UUID lineId;

    @Column(nullable = false)
    private UUID productId;

    @Column(nullable = false)
    private UUID warehouseId;

    private UUID locationId;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal quantity;

    @Column(nullable = false)
    private LocalDate postingDate;

    @Column(nullable = false)
    private Instant postedAt;

    @Column(nullable = false)
    private UUID postedBy;

    protected StockMovement() {
    }

    public StockMovement(StockDocument document, StockDocumentLine line) {
        this.organizationId = document.getOrganizationId();
        this.documentId = document.getId();
        this.lineId = line.getId();
        this.productId = line.getProductId();
        this.warehouseId = document.getWarehouseId();
        this.locationId = line.getLocationId();
        this.quantity = line.signedBaseQuantity();
        this.postingDate = document.getPostingDate();
        this.postedAt = document.getPostedAt();
        this.postedBy = document.getPostedBy();
    }

    public UUID getId() {
        return id;
    }

    public UUID getDocumentId() {
        return documentId;
    }

    public UUID getLineId() {
        return lineId;
    }

    public UUID getProductId() {
        return productId;
    }

    public UUID getWarehouseId() {
        return warehouseId;
    }

    public UUID getLocationId() {
        return locationId;
    }

    public BigDecimal getQuantity() {
        return quantity;
    }

    public LocalDate getPostingDate() {
        return postingDate;
    }

    public Instant getPostedAt() {
        return postedAt;
    }

    public UUID getPostedBy() {
        return postedBy;
    }
}
