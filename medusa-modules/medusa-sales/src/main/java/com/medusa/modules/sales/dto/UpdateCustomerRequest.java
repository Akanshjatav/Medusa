package com.medusa.modules.sales.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Replaces everything but the code, which cannot be changed. Contacts and addresses are the whole
 * new lists: one left out is removed, one with an ID is kept and changed.
 */
public record UpdateCustomerRequest(
        @NotBlank @Size(max = 200) String name,
        @Email @Size(max = 254) String email,
        @Size(max = 50) String phone,
        @Size(max = 1000) String billingAddress,
        @Size(max = 50) String taxNumber,
        @Min(0) @Max(365) Integer paymentTermsDays,
        @Size(max = 2000) String notes,
        @Size(max = CustomerLimits.MAX_CONTACTS) List<@NotNull @Valid ContactRequest> contacts,
        @Size(max = CustomerLimits.MAX_ADDRESSES) List<@NotNull @Valid AddressRequest> addresses) {

    public List<ContactRequest> contactsOrEmpty() {
        return contacts == null ? List.of() : contacts;
    }

    public List<AddressRequest> addressesOrEmpty() {
        return addresses == null ? List.of() : addresses;
    }
}
