package com.medusa.modules.sales.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Goods of one product that left on one posted dispatch.
 *
 * @param postingDate the organization's date of the dispatch
 * @param quantity in the product's base unit, all lines of the dispatch together
 */
public record DispatchedGoods(UUID dispatchId, String dispatchNumber, LocalDate postingDate, UUID warehouseId,
        UUID salesOrderId, String salesOrderNumber, UUID customerId, String customerCode, String customerName,
        BigDecimal quantity) {
}
