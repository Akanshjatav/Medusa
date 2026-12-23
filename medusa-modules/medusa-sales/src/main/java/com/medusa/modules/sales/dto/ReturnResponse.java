package com.medusa.modules.sales.dto;

import com.medusa.modules.sales.domain.ReturnStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record ReturnResponse(
        UUID id,
        String number,
        ReturnStatus status,
        SalesOrderSummary order,
        CustomerReference customer,
        WarehouseReference warehouse,
        String reason,
        String customerReference,
        String note,
        List<ReturnLineResponse> lines,
        Instant createdAt,
        Instant updatedAt,
        UUID createdBy,
        Instant postedAt,
        UUID postedBy,
        LocalDate postingDate,
        UUID stockDocumentId) {
}
