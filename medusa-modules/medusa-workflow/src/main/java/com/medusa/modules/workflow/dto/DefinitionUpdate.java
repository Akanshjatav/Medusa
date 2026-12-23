package com.medusa.modules.workflow.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** A flow's name and description. Its key and kind of record never change. */
public record DefinitionUpdate(@NotBlank @Size(max = 100) String name, @Size(max = 500) String description) {
}
