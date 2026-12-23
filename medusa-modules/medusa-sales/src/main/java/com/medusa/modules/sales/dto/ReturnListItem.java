package com.medusa.modules.sales.dto;

import com.medusa.modules.sales.domain.ReturnStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record ReturnListItem(
        UUID id,
        String number,
        ReturnStatus status,
        SalesOrderSummary order,
        CustomerReference customer,
        WarehouseReference warehouse,
        String reason,
        String customerReference,
        int lineCount,
        Instant createdAt,
        LocalDate postingDate) {
}
