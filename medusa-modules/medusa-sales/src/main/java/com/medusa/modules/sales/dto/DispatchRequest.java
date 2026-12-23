package com.medusa.modules.sales.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** A new dispatch, or all of a draft's contents; the lines replace the old ones. */
public record DispatchRequest(
        @Size(max = 100) String carrierReference,
        @Size(max = 2000) String note,
        @NotEmpty @Size(max = 200) List<@NotNull @Valid DispatchLineRequest> lines) {
}
