package com.medusa.modules.procurement.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;

/**
 * Makes a draft purchase order of an approved requisition.
 *
 * @param currency an ISO 4217 code; the organization's default currency when left out
 */
public record OrderFromRequisitionRequest(@NotNull UUID supplierId, @Pattern(regexp = "[A-Za-z]{3}") String currency) {
}
