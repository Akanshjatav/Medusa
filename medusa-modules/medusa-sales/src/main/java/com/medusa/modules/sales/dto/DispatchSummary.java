package com.medusa.modules.sales.dto;

import com.medusa.modules.sales.domain.DispatchStatus;
import java.time.LocalDate;
import java.util.UUID;

public record DispatchSummary(UUID id, String number, DispatchStatus status, LocalDate postingDate) {
}
