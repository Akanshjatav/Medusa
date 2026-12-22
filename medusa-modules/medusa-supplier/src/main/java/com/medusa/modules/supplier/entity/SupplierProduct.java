package com.medusa.modules.supplier.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;

/** A product a supplier sells. The product and unit belong to Inventory and are kept by ID. */
@Entity
@Table(name = "supplier_products")
public class SupplierProduct {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(nullable = false, updatable = false)
    private UUID supplierId;

    @Column(nullable = false, updatable = false)
    private UUID productId;

    private String supplierProductCode;
    private Integer leadTimeDays;
    private UUID purchaseUnitId;
    private String note;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private Instant updatedAt;

    protected SupplierProduct() {
    }

    public SupplierProduct(UUID organizationId, UUID supplierId, UUID productId) {
        this.organizationId = organizationId;
        this.supplierId = supplierId;
        this.productId = productId;
    }

    public void describe(String supplierProductCode, Integer leadTimeDays, UUID purchaseUnitId, String note) {
        this.supplierProductCode = supplierProductCode;
        this.leadTimeDays = leadTimeDays;
        this.purchaseUnitId = purchaseUnitId;
        this.note = note;
    }

    public UUID getId() {
        return id;
    }

    public UUID getSupplierId() {
        return supplierId;
    }

    public UUID getProductId() {
        return productId;
    }

    public String getSupplierProductCode() {
        return supplierProductCode;
    }

    public Integer getLeadTimeDays() {
        return leadTimeDays;
    }

    public UUID getPurchaseUnitId() {
        return purchaseUnitId;
    }

    public String getNote() {
        return note;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
