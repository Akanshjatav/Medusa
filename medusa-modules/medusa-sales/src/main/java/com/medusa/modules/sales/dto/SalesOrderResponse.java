package com.medusa.modules.sales.dto;

import com.medusa.modules.sales.domain.SalesOrderStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * @param address null until the customer has one
 * @param fullyReserved every line not yet dispatched is reserved in full; false for a draft
 */
public record SalesOrderResponse(
        UUID id,
        String number,
        SalesOrderStatus status,
        CustomerReference customer,
        WarehouseReference warehouse,
        LocalDate requestedOn,
        String customerReference,
        String note,
        AddressView address,
        boolean fullyReserved,
        List<SalesOrderLineResponse> lines,
        Instant createdAt,
        Instant updatedAt,
        UUID createdBy,
        Instant confirmedAt,
        UUID confirmedBy,
        Instant cancelledAt,
        UUID cancelledBy,
        Instant closedAt,
        UUID closedBy,
        List<DispatchSummary> dispatches,
        List<ReturnSummary> returns) {
}
