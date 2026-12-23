package com.medusa.modules.sales.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * A new customer return, or all of a draft's contents; the lines replace the old ones.
 *
 * @param reason why the goods come back, such as "Damaged in transit"
 * @param customerReference such as the customer's return number; optional
 */
public record ReturnRequest(
        @NotBlank @Size(max = 500) String reason,
        @Size(max = 100) String customerReference,
        @Size(max = 2000) String note,
        @NotEmpty @Size(max = 200) List<@NotNull @Valid ReturnLineRequest> lines) {
}
