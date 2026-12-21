package com.medusa.modules.inventory.dto;

import com.medusa.modules.inventory.domain.NewStockDocument;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * @param note why stock is adjusted; required, because nothing else explains the change
 * @param draft true to save it without moving stock; it can be posted later; left out means false
 */
public record StockAdjustmentRequest(
        @NotNull UUID warehouseId,
        @Size(max = 100) String reference,
        @NotBlank @Size(max = 2000) String note,
        Boolean draft,
        @NotEmpty @Size(max = NewStockDocument.MAX_LINES) List<@NotNull @Valid AdjustmentLineRequest> lines) {

    public boolean asDraft() {
        return Boolean.TRUE.equals(draft);
    }
}
