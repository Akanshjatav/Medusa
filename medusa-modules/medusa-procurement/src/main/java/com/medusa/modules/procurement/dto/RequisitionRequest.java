package com.medusa.modules.procurement.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** A new requisition, or all of a draft's contents; the lines replace the old ones. */
public record RequisitionRequest(
        @NotNull UUID warehouseId,
        LocalDate neededBy,
        @Size(max = 2000) String note,
        @NotEmpty @Size(max = 200) List<@NotNull @Valid RequisitionLineRequest> lines) {
}
