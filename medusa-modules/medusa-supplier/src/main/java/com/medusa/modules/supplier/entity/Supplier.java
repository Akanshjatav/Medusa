package com.medusa.modules.supplier.entity;

import com.medusa.modules.supplier.api.SupplierSummary;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;

/** Refers to its organization and creator by ID only, because their entities belong to core. */
@Entity
@Table(name = "supplier_suppliers")
public class Supplier {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(nullable = false, updatable = false)
    private String code;

    @Column(nullable = false)
    private String name;

    private UUID categoryId;
    private String contactName;
    private String email;
    private String phone;
    private String address;
    private String taxNumber;
    private Integer paymentTermsDays;
    private String notes;

    @Column(nullable = false)
    private boolean active;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private Instant updatedAt;

    @Column(nullable = false, updatable = false)
    private UUID createdBy;

    protected Supplier() {
    }

    /** New suppliers are active. @param code already upper case */
    public Supplier(UUID organizationId, UUID createdBy, String code) {
        this.organizationId = organizationId;
        this.createdBy = createdBy;
        this.code = code;
        this.active = true;
    }

    public void describe(SupplierDetails details) {
        this.name = details.name();
        this.categoryId = details.categoryId();
        this.contactName = details.contactName();
        this.email = details.email();
        this.phone = details.phone();
        this.address = details.address();
        this.taxNumber = details.taxNumber();
        this.paymentTermsDays = details.paymentTermsDays();
        this.notes = details.notes();
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public SupplierSummary summary() {
        return new SupplierSummary(id, code, name, active);
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public UUID getCategoryId() {
        return categoryId;
    }

    public SupplierDetails details() {
        return new SupplierDetails(name, categoryId, contactName, email, phone, address, taxNumber, paymentTermsDays,
                notes);
    }

    public boolean isActive() {
        return active;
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
}
