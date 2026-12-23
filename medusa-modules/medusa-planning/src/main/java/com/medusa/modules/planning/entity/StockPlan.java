package com.medusa.modules.planning.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** The stock to keep of one product in one warehouse, in its base unit. */
@Entity
@IdClass(StockPlan.Key.class)
@Table(name = "planning_stock_plans")
public class StockPlan {

    public record Key(UUID organizationId, UUID warehouseId, UUID productId) implements Serializable {
    }

    @Id
    private UUID organizationId;

    @Id
    private UUID warehouseId;

    @Id
    private UUID productId;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal minimum;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal reorderPoint;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal maximum;

    @Column(nullable = false)
    private int leadTimeDays;

    @Column(nullable = false)
    private Instant updatedAt;

    @Column(nullable = false)
    private UUID updatedBy;

    @Version
    private Long version;

    protected StockPlan() {
    }

    public StockPlan(UUID organizationId, UUID warehouseId, UUID productId) {
        this.organizationId = organizationId;
        this.warehouseId = warehouseId;
        this.productId = productId;
    }

    public void change(BigDecimal minimum, BigDecimal reorderPoint, BigDecimal maximum, int leadTimeDays, UUID by,
            Instant now) {
        this.minimum = minimum;
        this.reorderPoint = reorderPoint;
        this.maximum = maximum;
        this.leadTimeDays = leadTimeDays;
        this.updatedBy = by;
        this.updatedAt = now;
    }

    public UUID getWarehouseId() {
        return warehouseId;
    }

    public UUID getProductId() {
        return productId;
    }

    public BigDecimal getMinimum() {
        return minimum;
    }

    public BigDecimal getReorderPoint() {
        return reorderPoint;
    }

    public BigDecimal getMaximum() {
        return maximum;
    }

    public int getLeadTimeDays() {
        return leadTimeDays;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public UUID getUpdatedBy() {
        return updatedBy;
    }

    public Long getVersion() {
        return version;
    }
}
