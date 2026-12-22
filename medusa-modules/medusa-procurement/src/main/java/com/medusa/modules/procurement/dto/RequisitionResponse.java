package com.medusa.modules.procurement.dto;

import com.medusa.modules.procurement.domain.RequisitionStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** @param purchaseOrder set once an order was made from it */
public record RequisitionResponse(
        UUID id,
        String number,
        RequisitionStatus status,
        WarehouseReference warehouse,
        LocalDate neededBy,
        String note,
        List<RequisitionLineResponse> lines,
        OrderReference purchaseOrder,
        Instant createdAt,
        Instant updatedAt,
        UUID createdBy,
        Instant submittedAt,
        UUID submittedBy,
        Instant decidedAt,
        UUID decidedBy,
        String decisionNote) {
}
