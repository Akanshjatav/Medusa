package com.medusa.modules.reports.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Stock of one product in one warehouse, in its base unit.
 *
 * @param values one per currency it was bought in; empty when it never was on a priced order line
 */
public record StockRow(UUID productId, String productCode, String productName, String unitCode, UUID warehouseId,
        String warehouseCode, String warehouseName, BigDecimal onHand, BigDecimal reserved, BigDecimal inspection,
        BigDecimal blocked, BigDecimal available, List<Money> values) {
}
