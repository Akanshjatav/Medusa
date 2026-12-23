package com.medusa.modules.inventory.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/**
 * On-hand stock of one product at one place, read-only here: only posting changes it, through
 * single SQL statements (decision 28).
 */
@Entity
@Immutable
@Table(name = "inventory_stock_balances")
public class StockBalance {

    @Id
    private UUID id;

    @Column(nullable = false)
    private UUID organizationId;

    @Column(nullable = false)
    private UUID productId;

    @Column(nullable = false)
    private UUID warehouseId;

    private UUID locationId;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal onHand;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal reserved;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal inspection;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal blocked;

    @Column(nullable = false)
    private Instant updatedAt;

    protected StockBalance() {
    }

    public UUID getId() {
        return id;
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

    public BigDecimal getOnHand() {
        return onHand;
    }

    public BigDecimal getReserved() {
        return reserved;
    }

    public BigDecimal getInspection() {
        return inspection;
    }

    public BigDecimal getBlocked() {
        return blocked;
    }

    /** On hand minus reserved and held stock, never below zero. */
    public BigDecimal available() {
        return onHand.subtract(reserved).subtract(inspection).subtract(blocked).max(BigDecimal.ZERO);
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
