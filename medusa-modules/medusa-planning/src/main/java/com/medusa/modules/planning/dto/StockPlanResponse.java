package com.medusa.modules.planning.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Quantities in {@code unit}, the product's base unit. */
public record StockPlanResponse(WarehouseReference warehouse, ProductReference product, UnitReference unit,
        BigDecimal minimum, BigDecimal reorderPoint, BigDecimal maximum, int leadTimeDays, Instant updatedAt,
        UUID updatedBy, long version) {
}
