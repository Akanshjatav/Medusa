package com.medusa.modules.procurement.dto;

import jakarta.validation.constraints.Size;

/** @param note why; required when rejecting */
public record DecisionRequest(@Size(max = 2000) String note) {
}
