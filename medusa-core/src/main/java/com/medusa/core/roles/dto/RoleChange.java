package com.medusa.core.roles.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Set;

/** The role's name, description and complete set of permissions. */
public record RoleChange(
        @NotBlank @Size(max = 100) String name,
        @Size(max = 500) String description,
        @NotNull @Size(max = 500) Set<@NotBlank String> permissions) {
}
