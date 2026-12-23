package com.medusa.modules.quality.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** @param note such as what to check; optional */
public record ProductRuleRequest(@NotNull Boolean inspectOnReceipt, @Size(max = 500) String note) {
}
