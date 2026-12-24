package com.medusa.modules.inventory.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * One posted movement, for a report.
 *
 * @param documentType RECEIPT, ISSUE or ADJUSTMENT
 * @param reversal whether the document reverses another one
 * @param madeByModule whether another module made the document, such as a goods receipt or dispatch
 * @param quantity in the base unit; positive in, negative out
 * @param balanceAfter on hand of the product in the warehouse right after this movement
 */
public record StockMovementLine(UUID movementId, LocalDate postingDate, Instant postedAt, UUID documentId,
        String documentType, boolean reversal, boolean madeByModule, String reference, UUID productId,
        String productCode, String productName, String unitCode, UUID warehouseId, BigDecimal quantity,
        BigDecimal balanceAfter) {
}
