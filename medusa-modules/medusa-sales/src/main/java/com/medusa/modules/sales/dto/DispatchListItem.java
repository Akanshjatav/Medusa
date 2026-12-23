package com.medusa.modules.sales.dto;

import com.medusa.modules.sales.domain.DispatchStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record DispatchListItem(
        UUID id,
        String number,
        DispatchStatus status,
        SalesOrderSummary order,
        CustomerReference customer,
        WarehouseReference warehouse,
        String carrierReference,
        int lineCount,
        Instant createdAt,
        LocalDate postingDate) {
}
