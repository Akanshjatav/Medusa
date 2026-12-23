package com.medusa.core.roles.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Set;

/** A new role. The code never changes afterwards. */
public record RoleRequest(
        @NotNull @Pattern(regexp = "[a-z0-9][a-z0-9-]{0,49}",
                message = "must be up to 50 lowercase letters, digits and hyphens, starting with a letter or digit")
        String code,
        @NotBlank @Size(max = 100) String name,
        @Size(max = 500) String description,
        @NotNull @Size(max = 500) Set<@NotBlank String> permissions) {
}
