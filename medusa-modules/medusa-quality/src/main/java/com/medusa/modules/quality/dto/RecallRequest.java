package com.medusa.modules.quality.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * @param dispatchedFrom and {@code dispatchedTo}: the dispatch dates, both included, whose customers
 *     received goods that are called back
 * @param warehouseIds where the product's free stock is blocked
 */
public record RecallRequest(
        @NotNull UUID productId,
        @NotNull LocalDate dispatchedFrom,
        @NotNull LocalDate dispatchedTo,
        @NotBlank @Size(max = 500) String reason,
        @NotEmpty @Size(max = 20) List<@NotNull UUID> warehouseIds) {
}
