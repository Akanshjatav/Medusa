package com.medusa.modules.supplier.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * @param code letters, digits, - and _; stored upper case and never changed afterwards
 * @param paymentTermsDays days the organization has to pay an invoice, 0 to 365; optional
 */
public record CreateSupplierRequest(
        @NotBlank @Pattern(regexp = "\\s*[A-Za-z0-9][A-Za-z0-9_-]{0,19}\\s*") String code,
        @NotBlank @Size(max = 200) String name,
        UUID categoryId,
        @Size(max = 200) String contactName,
        @Email @Size(max = 254) String email,
        @Size(max = 50) String phone,
        @Size(max = 1000) String address,
        @Size(max = 50) String taxNumber,
        @Min(0) @Max(365) Integer paymentTermsDays,
        @Size(max = 2000) String notes) {

    public UpdateSupplierRequest details() {
        return new UpdateSupplierRequest(name, categoryId, contactName, email, phone, address, taxNumber,
                paymentTermsDays, notes);
    }
}
