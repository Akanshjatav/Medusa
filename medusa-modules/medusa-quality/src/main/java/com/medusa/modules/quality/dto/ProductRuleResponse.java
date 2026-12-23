package com.medusa.modules.quality.dto;

import java.time.Instant;
import java.util.UUID;

/** @param updatedAt null, as {@code updatedBy}, for a product that never had a rule */
public record ProductRuleResponse(ProductReference product, boolean inspectOnReceipt, String note, Instant updatedAt,
        UUID updatedBy) {
}
