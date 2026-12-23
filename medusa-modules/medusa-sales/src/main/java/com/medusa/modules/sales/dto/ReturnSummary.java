package com.medusa.modules.sales.dto;

import com.medusa.modules.sales.domain.ReturnStatus;
import java.time.LocalDate;
import java.util.UUID;

public record ReturnSummary(UUID id, String number, ReturnStatus status, LocalDate postingDate) {
}
