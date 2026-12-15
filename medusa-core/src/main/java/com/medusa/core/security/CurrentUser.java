package com.medusa.core.security;

import com.medusa.contracts.security.AuthenticatedUser;
import java.util.UUID;

/**
 * The authenticated user of a request, with the organization resolved from their membership. It is
 * the security principal, so controllers receive it through {@code @AuthenticationPrincipal}.
 * Modules see it as {@link AuthenticatedUser}.
 */
public record CurrentUser(UUID id, String username, UUID organizationId)
        implements AuthenticatedUser {
}
