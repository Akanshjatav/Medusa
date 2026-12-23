package com.medusa.modules.quality.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** A posted dispatch that sent the recalled product to a customer; quantity in the base unit. */
public record AffectedDispatch(UUID dispatchId, String dispatchNumber, LocalDate postingDate, UUID salesOrderId,
        String salesOrderNumber, UUID customerId, String customerCode, String customerName, BigDecimal quantity) {
}
