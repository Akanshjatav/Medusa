package com.medusa.modules.quality.dto;

import com.medusa.modules.quality.domain.RecallResolution;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** @param note why; needed to scrap */
public record RecallCloseRequest(@NotNull RecallResolution resolution, @Size(max = 500) String note) {
}
