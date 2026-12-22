package com.medusa.modules.procurement.dto;

import com.medusa.modules.procurement.domain.PurchaseOrderStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record PurchaseOrderListItem(
        UUID id,
        String number,
        PurchaseOrderStatus status,
        SupplierReference supplier,
        WarehouseReference warehouse,
        String currency,
        BigDecimal total,
        LocalDate expectedOn,
        String supplierReference,
        Instant createdAt,
        UUID createdBy) {
}
