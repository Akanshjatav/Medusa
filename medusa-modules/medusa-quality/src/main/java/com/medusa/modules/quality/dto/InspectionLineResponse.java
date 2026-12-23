package com.medusa.modules.quality.dto;

import java.math.BigDecimal;
import java.util.UUID;

/** Quantities in {@code unit}, the product's base unit; {@code waiting + blocked + released + scrapped = quantity}. */
public record InspectionLineResponse(UUID id, int lineNumber, ProductReference product, UnitReference unit,
        BigDecimal quantity, BigDecimal waiting, BigDecimal blocked, BigDecimal released, BigDecimal scrapped) {
}
