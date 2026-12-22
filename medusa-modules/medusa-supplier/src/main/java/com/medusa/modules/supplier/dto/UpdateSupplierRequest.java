package com.medusa.modules.supplier.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** Replaces everything but the code, which cannot be changed. */
public record UpdateSupplierRequest(
        @NotBlank @Size(max = 200) String name,
        UUID categoryId,
        @Size(max = 200) String contactName,
        @Email @Size(max = 254) String email,
        @Size(max = 50) String phone,
        @Size(max = 1000) String address,
        @Size(max = 50) String taxNumber,
        @Min(0) @Max(365) Integer paymentTermsDays,
        @Size(max = 2000) String notes) {
}
