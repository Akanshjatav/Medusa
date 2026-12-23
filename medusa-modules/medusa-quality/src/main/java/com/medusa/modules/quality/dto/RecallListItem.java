package com.medusa.modules.quality.dto;

import com.medusa.modules.quality.domain.RecallStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** @param blocked what the recall blocked in all warehouses together, in the base unit */
public record RecallListItem(UUID id, String number, RecallStatus status, ProductReference product,
        LocalDate dispatchedFrom, LocalDate dispatchedTo, String reason, BigDecimal blocked, Instant createdAt) {
}
