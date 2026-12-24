package com.medusa.modules.reports.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * One posted stock movement.
 *
 * @param kind such as Receipt, Issue, Adjustment, with "reversal" when it undoes another
 * @param balanceAfter on hand of the product in the warehouse after it
 */
public record MovementRow(LocalDate postingDate, Instant postedAt, UUID documentId, String kind, boolean madeByModule,
        String reference, UUID productId, String productCode, String productName, String unitCode, UUID warehouseId,
        String warehouseCode, String warehouseName, BigDecimal quantity, BigDecimal balanceAfter) {
}
