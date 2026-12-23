package com.medusa.modules.inventory.dto;

import com.medusa.modules.inventory.domain.StockDocumentStatus;
import com.medusa.modules.inventory.domain.StockDocumentType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Posting and cancellation fields are null until that happens.
 *
 * @param reversesId on a reversal, the document it undoes
 * @param reversedByIds the reversals of this document, oldest first
 * @param reversed true when they have undone it completely
 * @param madeByModule made by another module, such as a dispatch of Sales; it cannot be reversed here
 */
public record StockDocumentResponse(
        UUID id,
        StockDocumentType type,
        StockDocumentStatus status,
        UUID reversesId,
        List<UUID> reversedByIds,
        boolean reversed,
        boolean madeByModule,
        WarehouseReference warehouse,
        String reference,
        String note,
        LocalDate postingDate,
        Instant postedAt,
        UUID postedBy,
        Instant cancelledAt,
        UUID cancelledBy,
        Instant createdAt,
        UUID createdBy,
        List<StockDocumentLineResponse> lines) {
}
