package com.medusa.modules.quality.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

/** How goods of one product are inspected. A product without a rule is not inspected on receipt. */
@Entity
@IdClass(ProductRule.Key.class)
@Table(name = "quality_product_rules")
public class ProductRule {

    public record Key(UUID organizationId, UUID productId) implements Serializable {
    }

    @Id
    private UUID organizationId;

    @Id
    private UUID productId;

    @Column(nullable = false)
    private boolean inspectOnReceipt;

    private String note;

    @Column(nullable = false)
    private Instant updatedAt;

    @Column(nullable = false)
    private UUID updatedBy;

    @Version
    private Long version;

    protected ProductRule() {
    }

    public ProductRule(UUID organizationId, UUID productId) {
        this.organizationId = organizationId;
        this.productId = productId;
    }

    public void change(boolean inspectOnReceipt, String note, UUID by, Instant now) {
        this.inspectOnReceipt = inspectOnReceipt;
        this.note = note;
        this.updatedBy = by;
        this.updatedAt = now;
    }

    public UUID getProductId() {
        return productId;
    }

    public boolean isInspectOnReceipt() {
        return inspectOnReceipt;
    }

    public String getNote() {
        return note;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public UUID getUpdatedBy() {
        return updatedBy;
    }
}
