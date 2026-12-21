package com.medusa.modules.inventory.dto;

import com.medusa.modules.inventory.domain.NewStockDocument;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * A receipt or an issue.
 *
 * @param reference a business reference, such as a delivery note number
 * @param draft true to save it without moving stock; it can be posted later; left out means false
 */
public record StockMoveRequest(
        @NotNull UUID warehouseId,
        @Size(max = 100) String reference,
        @Size(max = 2000) String note,
        Boolean draft,
        @NotEmpty @Size(max = NewStockDocument.MAX_LINES) List<@NotNull @Valid StockLineRequest> lines) {

    public boolean asDraft() {
        return Boolean.TRUE.equals(draft);
    }
}
