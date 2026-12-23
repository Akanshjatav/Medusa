package com.medusa.modules.quality.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/** What a recall blocked in one warehouse, in the product's base unit. */
@Entity
@IdClass(RecallStock.Key.class)
@Table(name = "quality_recall_stock")
public class RecallStock implements Persistable<RecallStock.Key> {

    public record Key(UUID recallId, UUID warehouseId) implements Serializable {
    }

    @Id
    private UUID recallId;

    @Id
    private UUID warehouseId;

    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(nullable = false, updatable = false, precision = 19, scale = 4)
    private BigDecimal blocked;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal released = BigDecimal.ZERO;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal scrapped = BigDecimal.ZERO;

    private UUID stockDocumentId;

    @jakarta.persistence.Transient
    private boolean fresh;

    protected RecallStock() {
    }

    public RecallStock(UUID organizationId, UUID recallId, UUID warehouseId, BigDecimal blocked) {
        this.organizationId = organizationId;
        this.recallId = recallId;
        this.warehouseId = warehouseId;
        this.blocked = blocked;
        this.fresh = true;
    }

    public void released() {
        released = blocked;
    }

    public void scrapped(UUID documentId) {
        scrapped = blocked;
        stockDocumentId = documentId;
    }

    @Override
    public Key getId() {
        return new Key(recallId, warehouseId);
    }

    @Override
    public boolean isNew() {
        return fresh;
    }

    @jakarta.persistence.PostLoad
    @jakarta.persistence.PostPersist
    void stored() {
        fresh = false;
    }

    public UUID getRecallId() {
        return recallId;
    }

    public UUID getWarehouseId() {
        return warehouseId;
    }

    public BigDecimal getBlocked() {
        return blocked;
    }

    public BigDecimal getReleased() {
        return released;
    }

    public BigDecimal getScrapped() {
        return scrapped;
    }

    public UUID getStockDocumentId() {
        return stockDocumentId;
    }
}
