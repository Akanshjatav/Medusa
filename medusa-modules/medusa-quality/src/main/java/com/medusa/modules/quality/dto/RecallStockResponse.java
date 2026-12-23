package com.medusa.modules.quality.dto;

import java.math.BigDecimal;
import java.util.UUID;

/** In the product's base unit. @param stockDocumentId the stock issue of a scrap */
public record RecallStockResponse(WarehouseReference warehouse, BigDecimal blocked, BigDecimal released,
        BigDecimal scrapped, UUID stockDocumentId) {
}
