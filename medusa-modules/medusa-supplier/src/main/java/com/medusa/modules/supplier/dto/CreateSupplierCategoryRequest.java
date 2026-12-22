package com.medusa.modules.supplier.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** @param code letters, digits, - and _; stored upper case and never changed afterwards */
public record CreateSupplierCategoryRequest(
        @NotBlank @Pattern(regexp = "\\s*[A-Za-z0-9][A-Za-z0-9_-]{0,19}\\s*") String code,
        @NotBlank @Size(max = 200) String name,
        @Size(max = 2000) String description) {
}
