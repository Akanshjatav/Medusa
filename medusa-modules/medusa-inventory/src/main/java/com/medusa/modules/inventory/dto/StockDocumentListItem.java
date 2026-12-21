package com.medusa.modules.inventory.dto;

import com.medusa.modules.inventory.domain.StockDocumentStatus;
import com.medusa.modules.inventory.domain.StockDocumentType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * @param reversed true when reversals have undone this document completely
 * @param partlyReversed true when they have undone only a part of it
 */
public record StockDocumentListItem(
        UUID id,
        StockDocumentType type,
        StockDocumentStatus status,
        boolean reversed,
        boolean partlyReversed,
        WarehouseReference warehouse,
        String reference,
        LocalDate postingDate,
        Instant createdAt) {
}
