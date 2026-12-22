package com.medusa.modules.procurement.dto;

import java.math.BigDecimal;

public record RequisitionLineResponse(
        int lineNumber, ProductReference product, UnitReference unit, BigDecimal quantity, String note) {
}
