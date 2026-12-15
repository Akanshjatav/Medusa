package com.medusa.contracts.security;

import java.util.UUID;

/**
 * The user who sent the request. Controllers of modules receive it through Spring Security's
 * {@code @AuthenticationPrincipal}.
 */
public interface AuthenticatedUser {

    UUID id();

    String username();

    /**
     * The organization the user belongs to. Modules must limit every query to it, and must never
     * take an organization from the request instead.
     */
    UUID organizationId();
}
