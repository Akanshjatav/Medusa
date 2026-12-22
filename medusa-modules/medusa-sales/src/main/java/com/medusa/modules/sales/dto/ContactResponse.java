package com.medusa.modules.sales.dto;

import com.medusa.modules.sales.entity.CustomerContact;
import java.util.UUID;

public record ContactResponse(UUID id, String name, String role, String email, String phone, boolean primary) {

    public static ContactResponse from(CustomerContact source) {
        return new ContactResponse(source.getId(), source.getName(), source.getRole(), source.getEmail(),
                source.getPhone(), source.isPrimary());
    }
}
