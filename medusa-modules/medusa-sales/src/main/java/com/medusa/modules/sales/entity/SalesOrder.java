package com.medusa.modules.sales.entity;

import com.medusa.modules.sales.domain.SalesOrderStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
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
import org.hibernate.annotations.UuidGenerator;

/** A customer's order for goods from one warehouse. Lines are stored apart, in {@link SalesOrderLine}. */
@Entity
@Table(name = "sales_orders")
public class SalesOrder {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(nullable = false, updatable = false)
    private String number;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SalesOrderStatus status;

    @Column(nullable = false)
    private UUID customerId;

    @Column(nullable = false)
    private UUID warehouseId;

    private LocalDate requestedOn;
    private String customerReference;
    private String note;

    @Embedded
    private DeliveryAddress address;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    /** Set on every change, also one of the lines only. */
    @Column(nullable = false)
    private Instant updatedAt;

    @Column(nullable = false, updatable = false)
    private UUID createdBy;

    private Instant confirmedAt;
    private UUID confirmedBy;
    private Instant cancelledAt;
    private UUID cancelledBy;
    private Instant closedAt;
    private UUID closedBy;

    @Version
    private long version;

    protected SalesOrder() {
    }

    public SalesOrder(UUID organizationId, String number, UUID createdBy) {
        this.organizationId = organizationId;
        this.number = number;
        this.createdBy = createdBy;
        this.status = SalesOrderStatus.DRAFT;
    }

    /** Texts already cleaned. @param address null when the customer has no address yet */
    public void describe(UUID customerId, UUID warehouseId, LocalDate requestedOn, String customerReference,
            String note, DeliveryAddress address) {
        this.customerId = customerId;
        this.warehouseId = warehouseId;
        this.requestedOn = requestedOn;
        this.customerReference = customerReference;
        this.note = note;
        this.address = address;
    }

    public void touch(Instant now) {
        updatedAt = now;
    }

    public void confirm(UUID by, Instant at) {
        updatedAt = at;
        status = SalesOrderStatus.CONFIRMED;
        confirmedBy = by;
        confirmedAt = at;
    }

    public void cancel(UUID by, Instant at) {
        updatedAt = at;
        status = SalesOrderStatus.CANCELLED;
        cancelledBy = by;
        cancelledAt = at;
    }

    /** After a dispatch was posted. @param complete nothing is left to dispatch */
    public void dispatched(boolean complete, Instant at) {
        updatedAt = at;
        status = complete ? SalesOrderStatus.DISPATCHED : SalesOrderStatus.PARTLY_DISPATCHED;
    }

    /** Nothing more will be dispatched. */
    public void close(UUID by, Instant at) {
        updatedAt = at;
        status = SalesOrderStatus.CLOSED;
        closedBy = by;
        closedAt = at;
    }

    public Instant getClosedAt() {
        return closedAt;
    }

    public UUID getClosedBy() {
        return closedBy;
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

    public SalesOrderStatus getStatus() {
        return status;
    }

    public UUID getCustomerId() {
        return customerId;
    }

    public UUID getWarehouseId() {
        return warehouseId;
    }

    public LocalDate getRequestedOn() {
        return requestedOn;
    }

    public String getCustomerReference() {
        return customerReference;
    }

    public String getNote() {
        return note;
    }

    /** Null when the order has no address yet. */
    public DeliveryAddress getAddress() {
        return address == null || address.line1() == null ? null : address;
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

    public Instant getConfirmedAt() {
        return confirmedAt;
    }

    public UUID getConfirmedBy() {
        return confirmedBy;
    }

    public Instant getCancelledAt() {
        return cancelledAt;
    }

    public UUID getCancelledBy() {
        return cancelledBy;
    }
}
