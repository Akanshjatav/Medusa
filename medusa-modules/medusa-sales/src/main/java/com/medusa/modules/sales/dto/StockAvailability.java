package com.medusa.modules.sales.dto;

import java.math.BigDecimal;
import java.util.UUID;

/** A product's stock in one warehouse, in its base unit. @param available on hand minus reserved */
public record StockAvailability(UUID productId, UnitReference baseUnit, BigDecimal onHand, BigDecimal reserved,
        BigDecimal available) {
}
