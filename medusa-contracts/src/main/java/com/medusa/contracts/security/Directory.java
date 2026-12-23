package com.medusa.contracts.security;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The installation's roles and an organization's people, for modules that assign work to them.
 * Roles are named by their code and people by their username, so references survive moving
 * configuration between installations. Since contract version 1.3.
 */
public interface Directory {

    /** Whether a role with this code exists. */
    boolean roleExists(String roleCode);

    /** The active user of the organization with this username, if there is one. */
    Optional<UUID> userId(UUID organizationId, String username);

    /** The codes of the user's roles. */
    Set<String> roleCodes(UUID userId);

    /** Usernames by user ID, for the IDs that name a user. */
    Map<UUID, String> usernames(Collection<UUID> userIds);
}
