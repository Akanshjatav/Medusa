package com.medusa.core.authentication.dto;

import java.util.List;
import java.util.UUID;

public record CurrentUserResponse(
        UUID id,
        String username,
        String email,
        OrganizationSummary organization,
        List<String> roles,
        List<String> permissions) {

    public record OrganizationSummary(UUID id, String code, String name) {
    }
}
