package com.medusa.core.roles.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A role with its permission keys and the organization's people who hold it. */
public record RoleDetailResponse(UUID id, String code, String name, String description, boolean builtIn,
        List<String> permissions, List<String> holders, Instant updatedAt) {
}
