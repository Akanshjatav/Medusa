package com.medusa.modules.procurement.api;

import java.math.BigDecimal;
import java.util.UUID;

/** Received quantity of a product in one unit and currency, and what it cost, on priced lines. */
public record ReceivedValue(UUID productId, UUID unitId, String currency, BigDecimal quantity, BigDecimal value) {
}
