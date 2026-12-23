package com.medusa.modules.planning.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * A product to reorder, in its base unit.
 *
 * @param available on hand less reserved and held stock
 * @param onOrder still to come on purchase orders
 * @param requested on requisitions not yet ordered
 * @param projected available + onOrder + requested
 * @param belowMinimum available is under the minimum: order now
 * @param quantity what to order to reach the maximum
 * @param neededBy today plus the lead time
 */
public record Suggestion(ProductReference product, UnitReference unit, BigDecimal minimum, BigDecimal reorderPoint,
        BigDecimal maximum, BigDecimal available, BigDecimal onOrder, BigDecimal requested, BigDecimal projected,
        boolean belowMinimum, BigDecimal quantity, LocalDate neededBy) {
}
