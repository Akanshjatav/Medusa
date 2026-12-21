package com.medusa.modules.inventory.dto;

import com.medusa.modules.inventory.domain.NewStockDocument;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * @param note why the document is reversed
 * @param lines what to reverse; left out for everything that is not reversed yet
 */
public record ReverseStockRequest(
        @NotBlank @Size(max = 2000) String note,
        @Size(min = 1, max = NewStockDocument.MAX_LINES) List<@NotNull @Valid ReverseStockLineRequest> lines) {
}
