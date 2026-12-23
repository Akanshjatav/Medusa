package com.medusa.modules.sales.entity;

import com.medusa.modules.sales.domain.ReturnStatus;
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
import org.hibernate.annotations.UuidGenerator;

/**
 * Dispatched goods a customer sends back, for one sales order. Lines are stored apart, in
 * {@link CustomerReturnLine}. Named so to keep clear of the Java keyword.
 */
@Entity
@Table(name = "sales_returns")
public class CustomerReturn {

    /** Names the return in Inventory's idempotency log. */
    public static final String KEY_PREFIX = "sales.return:";

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(nullable = false, updatable = false)
    private String number;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ReturnStatus status;

    @Column(nullable = false, updatable = false)
    private UUID salesOrderId;

    @Column(nullable = false, updatable = false)
    private UUID warehouseId;

    @Column(nullable = false)
    private String reason;

    private String customerReference;
    private String note;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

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

    protected CustomerReturn() {
    }

    public CustomerReturn(UUID organizationId, String number, UUID salesOrderId, UUID warehouseId, UUID createdBy) {
        this.organizationId = organizationId;
        this.number = number;
        this.salesOrderId = salesOrderId;
        this.warehouseId = warehouseId;
        this.createdBy = createdBy;
        this.status = ReturnStatus.DRAFT;
    }

    public String key() {
        return KEY_PREFIX + id;
    }

    public void describe(String reason, String customerReference, String note, Instant now) {
        this.reason = reason;
        this.customerReference = customerReference;
        this.note = note;
        this.updatedAt = now;
    }

    public void post(UUID by, Instant at, LocalDate postingDate, UUID stockDocumentId) {
        this.status = ReturnStatus.POSTED;
        this.postedBy = by;
        this.postedAt = at;
        this.postingDate = postingDate;
        this.stockDocumentId = stockDocumentId;
        this.updatedAt = at;
    }

    public void cancel(Instant at) {
        this.status = ReturnStatus.CANCELLED;
        this.updatedAt = at;
    }

    public UUID getId() {
        return id;
    }

    public String getNumber() {
        return number;
    }

    public ReturnStatus getStatus() {
        return status;
    }

    public UUID getSalesOrderId() {
        return salesOrderId;
    }

    public UUID getWarehouseId() {
        return warehouseId;
    }

    public String getReason() {
        return reason;
    }

    public String getCustomerReference() {
        return customerReference;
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
