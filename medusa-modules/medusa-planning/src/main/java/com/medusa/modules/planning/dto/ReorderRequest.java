package com.medusa.modules.planning.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * @param productIds which suggestions to order; all of the warehouse's when empty or left out
 * @param note copied to the requisition; optional
 */
public record ReorderRequest(@NotNull UUID warehouseId, @Size(max = 200) List<@NotNull UUID> productIds,
        @Size(max = 2000) String note) {
}
