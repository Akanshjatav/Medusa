package com.medusa.modules.reports.dto;

import java.math.BigDecimal;
import java.util.UUID;

/** Sales quantities in the period, in base units. The customer fields are empty by product. */
public record SalesRow(UUID customerId, String customerCode, String customerName, UUID productId, String productCode,
        String productName, String unitCode, BigDecimal ordered, BigDecimal dispatched, BigDecimal returned) {
}
