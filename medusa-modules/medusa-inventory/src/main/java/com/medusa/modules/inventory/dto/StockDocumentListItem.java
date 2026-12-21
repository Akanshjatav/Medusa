package com.medusa.modules.inventory.dto;

import com.medusa.modules.inventory.domain.StockDocumentStatus;
import com.medusa.modules.inventory.domain.StockDocumentType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** @param reversed true when a reversal has undone this document */
public record StockDocumentListItem(
        UUID id,
        StockDocumentType type,
        StockDocumentStatus status,
        boolean reversed,
        WarehouseReference warehouse,
        String reference,
        LocalDate postingDate,
        Instant createdAt) {
}
