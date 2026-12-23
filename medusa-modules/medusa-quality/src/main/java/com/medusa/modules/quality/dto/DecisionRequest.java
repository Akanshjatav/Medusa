package com.medusa.modules.quality.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Decisions made together; all are made, or none.
 *
 * @param lines each line and stage at most once
 * @param note why; needed to block or scrap
 */
public record DecisionRequest(
        @NotEmpty @Size(max = 200) List<@NotNull @Valid DecisionLineRequest> lines,
        @Size(max = 500) String note) {
}
