package com.medusa.modules.sales.api;

import java.math.BigDecimal;
import java.util.UUID;

/** What one customer ordered, received and sent back of one product in a period, in base units. */
public record SalesQuantity(UUID customerId, String customerCode, String customerName, UUID productId,
        BigDecimal ordered, BigDecimal dispatched, BigDecimal returned) {
}
