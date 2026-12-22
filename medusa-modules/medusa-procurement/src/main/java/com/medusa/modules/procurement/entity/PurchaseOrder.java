package com.medusa.modules.procurement.entity;

import com.medusa.modules.procurement.domain.PurchaseOrderStatus;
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

/** An order to a supplier, delivered to one warehouse. The service checks every status change. */
@Entity
@Table(name = "procurement_purchase_orders")
public class PurchaseOrder {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(nullable = false, updatable = false)
    private String number;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PurchaseOrderStatus status;

    @Column(nullable = false)
    private UUID supplierId;

    @Column(nullable = false)
    private UUID warehouseId;

    @Column(nullable = false)
    private String currency;

    private LocalDate expectedOn;
    private String supplierReference;
    private String note;

    @Column(updatable = false)
    private UUID requisitionId;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private Instant updatedAt;

    @Column(nullable = false, updatable = false)
    private UUID createdBy;

    private Instant submittedAt;
    private UUID submittedBy;
    private Instant decidedAt;
    private UUID decidedBy;
    private String decisionNote;
    private Instant orderedAt;
    private UUID orderedBy;
    private Instant closedAt;
    private UUID closedBy;

    @Version
    private long version;

    protected PurchaseOrder() {
    }

    public PurchaseOrder(UUID organizationId, String number, UUID createdBy, UUID requisitionId) {
        this.organizationId = organizationId;
        this.number = number;
        this.createdBy = createdBy;
        this.requisitionId = requisitionId;
        this.status = PurchaseOrderStatus.DRAFT;
    }

    public void describe(UUID supplierId, UUID warehouseId, String currency, LocalDate expectedOn,
            String supplierReference, String note) {
        this.supplierId = supplierId;
        this.warehouseId = warehouseId;
        this.currency = currency;
        this.expectedOn = expectedOn;
        this.supplierReference = supplierReference;
        this.note = note;
    }

    public void submit(UUID by, Instant at) {
        status = PurchaseOrderStatus.SUBMITTED;
        submittedBy = by;
        submittedAt = at;
        decidedBy = null;
        decidedAt = null;
        decisionNote = null;
    }

    public void decide(boolean approved, UUID by, Instant at, String note) {
        status = approved ? PurchaseOrderStatus.APPROVED : PurchaseOrderStatus.REJECTED;
        decidedBy = by;
        decidedAt = at;
        decisionNote = note;
    }

    public void reopen() {
        status = PurchaseOrderStatus.DRAFT;
    }

    public void cancel() {
        status = PurchaseOrderStatus.CANCELLED;
    }

    /** Sent to the supplier. */
    public void order(UUID by, Instant at) {
        status = PurchaseOrderStatus.ORDERED;
        orderedBy = by;
        orderedAt = at;
    }

    /** After a posted goods receipt. */
    public void received(boolean everything) {
        status = everything ? PurchaseOrderStatus.RECEIVED : PurchaseOrderStatus.PARTLY_RECEIVED;
    }

    /** Nothing more is expected. */
    public void close(UUID by, Instant at) {
        status = PurchaseOrderStatus.CLOSED;
        closedBy = by;
        closedAt = at;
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

    public PurchaseOrderStatus getStatus() {
        return status;
    }

    public UUID getSupplierId() {
        return supplierId;
    }

    public UUID getWarehouseId() {
        return warehouseId;
    }

    public String getCurrency() {
        return currency;
    }

    public LocalDate getExpectedOn() {
        return expectedOn;
    }

    public String getSupplierReference() {
        return supplierReference;
    }

    public UUID getRequisitionId() {
        return requisitionId;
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

    public Instant getSubmittedAt() {
        return submittedAt;
    }

    public UUID getSubmittedBy() {
        return submittedBy;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }

    public UUID getDecidedBy() {
        return decidedBy;
    }

    public String getDecisionNote() {
        return decisionNote;
    }

    public Instant getOrderedAt() {
        return orderedAt;
    }

    public UUID getOrderedBy() {
        return orderedBy;
    }

    public Instant getClosedAt() {
        return closedAt;
    }

    public UUID getClosedBy() {
        return closedBy;
    }
}
