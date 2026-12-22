package com.medusa.modules.inventory.api;

import java.math.BigDecimal;

/**
 * A holder's reservation after a request, in the product's base unit.
 *
 * @param requested what the request asked for
 * @param reserved what is reserved now; less than requested only for a partial request
 */
public record ReservedStock(String holder, BigDecimal requested, BigDecimal reserved) {
}
