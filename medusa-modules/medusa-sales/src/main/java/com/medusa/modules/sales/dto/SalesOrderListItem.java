package com.medusa.modules.sales.dto;

import com.medusa.modules.sales.domain.SalesOrderStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record SalesOrderListItem(
        UUID id,
        String number,
        SalesOrderStatus status,
        CustomerReference customer,
        WarehouseReference warehouse,
        LocalDate requestedOn,
        String customerReference,
        int lineCount,
        boolean fullyReserved,
        Instant createdAt) {
}
