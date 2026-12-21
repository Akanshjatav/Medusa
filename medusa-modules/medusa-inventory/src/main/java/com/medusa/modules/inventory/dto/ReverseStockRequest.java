package com.medusa.modules.inventory.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** @param note why the document is reversed */
public record ReverseStockRequest(@NotBlank @Size(max = 2000) String note) {
}
