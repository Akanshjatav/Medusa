package com.medusa.modules.procurement.dto;

import com.medusa.modules.procurement.domain.RequisitionStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record RequisitionListItem(
        UUID id,
        String number,
        RequisitionStatus status,
        WarehouseReference warehouse,
        LocalDate neededBy,
        int lineCount,
        Instant createdAt,
        UUID createdBy) {
}
