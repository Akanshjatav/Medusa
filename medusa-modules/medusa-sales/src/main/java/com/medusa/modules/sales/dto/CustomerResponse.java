package com.medusa.modules.sales.dto;

import com.medusa.modules.sales.entity.Customer;
import com.medusa.modules.sales.entity.CustomerDetails;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Optional fields are null when empty. Contacts and addresses come in their saved order. */
public record CustomerResponse(
        UUID id,
        String code,
        String name,
        String email,
        String phone,
        String billingAddress,
        String taxNumber,
        Integer paymentTermsDays,
        String notes,
        boolean active,
        List<ContactResponse> contacts,
        List<AddressResponse> addresses,
        Instant createdAt,
        Instant updatedAt,
        UUID createdBy) {

    public static CustomerResponse from(Customer source) {
        CustomerDetails details = source.details();
        return new CustomerResponse(source.getId(), source.getCode(), details.name(), details.email(),
                details.phone(), details.billingAddress(), details.taxNumber(), details.paymentTermsDays(),
                details.notes(), source.isActive(), source.contacts().stream().map(ContactResponse::from).toList(),
                source.addresses().stream().map(AddressResponse::from).toList(), source.getCreatedAt(),
                source.getUpdatedAt(), source.getCreatedBy());
    }
}
