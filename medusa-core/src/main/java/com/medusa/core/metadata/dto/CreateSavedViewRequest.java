package com.medusa.core.metadata.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/** @param list which list the view is for, such as {@code inventory.products} */
public record CreateSavedViewRequest(@NotNull String list, @NotNull @Valid SavedViewRequest view) {
}
