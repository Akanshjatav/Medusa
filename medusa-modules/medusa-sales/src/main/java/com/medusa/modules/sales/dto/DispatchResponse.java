package com.medusa.modules.sales.dto;

import com.medusa.modules.sales.domain.DispatchStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** @param address the order's delivery address */
public record DispatchResponse(
        UUID id,
        String number,
        DispatchStatus status,
        SalesOrderSummary order,
        CustomerReference customer,
        WarehouseReference warehouse,
        AddressView address,
        String carrierReference,
        String note,
        List<DispatchLineResponse> lines,
        Instant createdAt,
        Instant updatedAt,
        UUID createdBy,
        Instant postedAt,
        UUID postedBy,
        LocalDate postingDate,
        UUID stockDocumentId) {
}
