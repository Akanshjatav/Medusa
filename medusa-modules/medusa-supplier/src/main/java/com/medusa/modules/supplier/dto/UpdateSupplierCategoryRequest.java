package com.medusa.modules.supplier.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The code cannot be changed, so it is not part of this request. */
public record UpdateSupplierCategoryRequest(@NotBlank @Size(max = 200) String name, @Size(max = 2000) String description) {
}
