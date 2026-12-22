package com.medusa.core.metadata.dto;

import jakarta.validation.constraints.NotNull;

public record CustomFieldOptionRequest(@NotNull String value, @NotNull String label) {
}
