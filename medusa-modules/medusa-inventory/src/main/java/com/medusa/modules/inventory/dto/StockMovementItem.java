package com.medusa.modules.inventory.dto;

import com.medusa.modules.inventory.domain.StockDocumentType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** One ledger entry. {@code quantity} is signed and in the product's base unit. */
public record StockMovementItem(
        UUID id,
        UUID documentId,
        StockDocumentType documentType,
        ProductReference product,
        WarehouseReference warehouse,
        UUID locationId,
        BigDecimal quantity,
        UnitReference unit,
        LocalDate postingDate,
        Instant postedAt,
        UUID postedBy) {
}
