package com.medusa.modules.quality.dto;

import com.medusa.modules.quality.domain.InspectionStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * @param waiting and {@code blocked}: totals over the lines, in base units; only meaningful when the
 *     inspection has one product
 */
public record InspectionListItem(UUID id, String number, InspectionStatus status, String source,
        String sourceReference, WarehouseReference warehouse, int lineCount, BigDecimal waiting, BigDecimal blocked,
        Instant createdAt, Instant updatedAt) {
}
