package com.medusa.modules.procurement.dto;

import com.medusa.modules.procurement.domain.PurchaseOrderStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * @param total of the priced lines, rounded to the currency
 * @param approvalId the order's latest approval through a flow; null when it never had one
 */
public record PurchaseOrderResponse(
        UUID id,
        String number,
        PurchaseOrderStatus status,
        SupplierReference supplier,
        WarehouseReference warehouse,
        String currency,
        BigDecimal total,
        LocalDate expectedOn,
        String supplierReference,
        String note,
        RequisitionReference requisition,
        List<OrderLineResponse> lines,
        Instant createdAt,
        Instant updatedAt,
        UUID createdBy,
        Instant submittedAt,
        UUID submittedBy,
        Instant decidedAt,
        UUID decidedBy,
        String decisionNote,
        Instant orderedAt,
        UUID orderedBy,
        Instant closedAt,
        UUID closedBy,
        UUID approvalId) {
}
