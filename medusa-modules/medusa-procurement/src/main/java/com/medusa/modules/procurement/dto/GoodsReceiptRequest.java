package com.medusa.modules.procurement.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * A new draft receipt, or all of a draft's contents; the lines replace the old ones.
 *
 * @param deliveryNote the supplier's delivery note number
 */
public record GoodsReceiptRequest(
        @Size(max = 100) String deliveryNote,
        @Size(max = 2000) String note,
        @NotEmpty @Size(max = 200) List<@NotNull @Valid GoodsReceiptLineRequest> lines) {
}
