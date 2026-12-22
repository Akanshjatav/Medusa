package com.medusa.modules.procurement.dto;

import com.medusa.modules.procurement.domain.GoodsReceiptStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record GoodsReceiptListItem(
        UUID id,
        String number,
        GoodsReceiptStatus status,
        OrderReference purchaseOrder,
        SupplierReference supplier,
        WarehouseReference warehouse,
        String deliveryNote,
        int lineCount,
        Instant createdAt,
        UUID createdBy,
        LocalDate postingDate) {
}
