package com.medusa.modules.inventory.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Code and decimal places cannot be changed, so they are not part of this request. */
public record UpdateUnitRequest(@NotBlank @Size(max = 100) String name) {
}
