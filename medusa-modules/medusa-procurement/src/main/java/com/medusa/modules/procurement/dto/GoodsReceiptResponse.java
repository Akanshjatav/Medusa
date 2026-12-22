package com.medusa.modules.procurement.dto;

import com.medusa.modules.procurement.domain.GoodsReceiptStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * @param postingDate the organization's date of the stock posting
 * @param stockDocumentId Inventory's stock document; set once posted
 */
public record GoodsReceiptResponse(
        UUID id,
        String number,
        GoodsReceiptStatus status,
        OrderReference purchaseOrder,
        SupplierReference supplier,
        WarehouseReference warehouse,
        String deliveryNote,
        String note,
        List<GoodsReceiptLineResponse> lines,
        Instant createdAt,
        Instant updatedAt,
        UUID createdBy,
        Instant postedAt,
        UUID postedBy,
        LocalDate postingDate,
        UUID stockDocumentId) {
}
