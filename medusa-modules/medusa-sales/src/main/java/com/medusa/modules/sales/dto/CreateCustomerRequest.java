package com.medusa.modules.sales.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * @param code letters, digits, - and _; stored upper case and never changed afterwards
 * @param paymentTermsDays days the customer has to pay an invoice, 0 to 365; optional
 */
public record CreateCustomerRequest(
        @NotBlank @Pattern(regexp = "\\s*[A-Za-z0-9][A-Za-z0-9_-]{0,19}\\s*") String code,
        @NotBlank @Size(max = 200) String name,
        @Email @Size(max = 254) String email,
        @Size(max = 50) String phone,
        @Size(max = 1000) String billingAddress,
        @Size(max = 50) String taxNumber,
        @Min(0) @Max(365) Integer paymentTermsDays,
        @Size(max = 2000) String notes,
        @Size(max = CustomerLimits.MAX_CONTACTS) List<@NotNull @Valid ContactRequest> contacts,
        @Size(max = CustomerLimits.MAX_ADDRESSES) List<@NotNull @Valid AddressRequest> addresses) {

    public UpdateCustomerRequest details() {
        return new UpdateCustomerRequest(name, email, phone, billingAddress, taxNumber, paymentTermsDays, notes,
                contacts, addresses);
    }
}
