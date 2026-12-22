package com.medusa.modules.sales.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * @param id an existing contact to keep, or null for a new one
 * @param primary may be left out for false
 */
public record ContactRequest(
        UUID id,
        @NotBlank @Size(max = 200) String name,
        @Size(max = 100) String role,
        @Email @Size(max = 254) String email,
        @Size(max = 50) String phone,
        Boolean primary) {

    public boolean isPrimary() {
        return Boolean.TRUE.equals(primary);
    }
}
