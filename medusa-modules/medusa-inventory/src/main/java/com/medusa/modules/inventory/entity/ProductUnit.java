package com.medusa.modules.inventory.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

/** Another unit a product can be counted in: {@code factor} base units make one of it. */
@Embeddable
public class ProductUnit {

    @Column(nullable = false)
    private UUID organizationId;

    @Column(nullable = false)
    private UUID unitId;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal factor;

    protected ProductUnit() {
    }

    public ProductUnit(UUID organizationId, UUID unitId, BigDecimal factor) {
        this.organizationId = organizationId;
        this.unitId = unitId;
        this.factor = factor;
    }

    public UUID getUnitId() {
        return unitId;
    }

    public BigDecimal getFactor() {
        return factor;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ProductUnit unit
                && Objects.equals(unitId, unit.unitId)
                && factor != null && unit.factor != null && factor.compareTo(unit.factor) == 0;
    }

    @Override
    public int hashCode() {
        return Objects.hash(unitId);
    }
}
