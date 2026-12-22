package com.medusa.modules.inventory.api;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * A unit a product may be counted in.
 *
 * @param factor how many base units one of this unit is; 1 for the base unit
 * @param decimalPlaces how many decimals a quantity in this unit may have
 */
public record ProductUnitSummary(UUID unitId, String code, String name, BigDecimal factor, int decimalPlaces) {
}
