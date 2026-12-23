package com.medusa.modules.procurement.api;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Stock of one product on its way to one warehouse, in the product's base unit.
 *
 * @param onOrder still to be received on purchase orders that were submitted, approved or ordered
 * @param requested on requisitions not yet ordered: drafts, submitted and approved ones
 */
public record IncomingStock(UUID productId, UUID warehouseId, BigDecimal onOrder, BigDecimal requested) {
}
