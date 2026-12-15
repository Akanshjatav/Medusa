package com.medusa.core.users.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Set;
import java.util.UUID;

/** The complete set of roles the user should have. An empty set removes them all. */
public record AssignRolesRequest(@NotNull @Size(max = 50) Set<@NotNull UUID> roleIds) {
}
