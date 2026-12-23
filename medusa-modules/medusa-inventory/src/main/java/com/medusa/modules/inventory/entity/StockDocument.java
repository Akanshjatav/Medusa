package com.medusa.modules.inventory.entity;

import com.medusa.modules.inventory.domain.StockDocumentStatus;
import com.medusa.modules.inventory.domain.StockDocumentType;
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

/**
 * A stock transaction of one organization in one warehouse. Its lines are
 * {@link StockDocumentLine}s. Once posted or cancelled it never changes; the database refuses it
 * too (V2 migration).
 */
@Entity
@Table(name = "inventory_stock_documents")
public class StockDocument {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private StockDocumentType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StockDocumentStatus status;

    @Column(nullable = false, updatable = false)
    private UUID warehouseId;

    /** The document this one undoes; set only on a reversal. */
    @Column(updatable = false)
    private UUID reversesId;

    /** Made by another module through the published API, and undone only there. */
    @Column(name = "made_by_module", nullable = false)
    private boolean madeByModule;

    private String reference;

    private String note;

    private LocalDate postingDate;

    private Instant postedAt;

    private UUID postedBy;

    private Instant cancelledAt;

    private UUID cancelledBy;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private Instant updatedAt;

    @Column(nullable = false, updatable = false)
    private UUID createdBy;

    @Version
    private long version;

    protected StockDocument() {
    }

    /** New documents are drafts. */
    public StockDocument(UUID organizationId, UUID createdBy, StockDocumentType type, UUID warehouseId,
            String reference, String note) {
        this.organizationId = organizationId;
        this.createdBy = createdBy;
        this.type = type;
        this.warehouseId = warehouseId;
        this.reference = reference;
        this.note = note;
        this.status = StockDocumentStatus.DRAFT;
    }

    /** Undoes {@code original}, a posted document of the same organization. */
    public static StockDocument reversalOf(StockDocument original, UUID createdBy, String note) {
        StockDocument reversal = new StockDocument(original.organizationId, createdBy, StockDocumentType.REVERSAL,
                original.warehouseId, original.reference, note);
        reversal.reversesId = original.id;
        return reversal;
    }

    /** The caller has checked that this is a draft. */
    public void markPosted(LocalDate postingDate, Instant postedAt, UUID postedBy) {
        this.status = StockDocumentStatus.POSTED;
        this.postingDate = postingDate;
        this.postedAt = postedAt;
        this.postedBy = postedBy;
    }

    /** The caller has checked that this is a draft. */
    public void markCancelled(Instant cancelledAt, UUID cancelledBy) {
        this.status = StockDocumentStatus.CANCELLED;
        this.cancelledAt = cancelledAt;
        this.cancelledBy = cancelledBy;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public StockDocumentType getType() {
        return type;
    }

    public StockDocumentStatus getStatus() {
        return status;
    }

    public UUID getWarehouseId() {
        return warehouseId;
    }

    public UUID getReversesId() {
        return reversesId;
    }

    public boolean isMadeByModule() {
        return madeByModule;
    }

    public void madeByModule() {
        madeByModule = true;
    }

    public String getReference() {
        return reference;
    }

    public String getNote() {
        return note;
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

    public Instant getCancelledAt() {
        return cancelledAt;
    }

    public UUID getCancelledBy() {
        return cancelledBy;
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
