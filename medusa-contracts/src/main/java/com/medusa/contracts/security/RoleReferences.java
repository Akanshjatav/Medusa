package com.medusa.contracts.security;

import java.util.List;
import java.util.UUID;

/**
 * Optional: a module whose saved settings name roles by code, such as approval flows or business
 * rules. A role that something names cannot be deleted. Since contract version 1.5.
 */
public interface RoleReferences {

    /** What in the organization names the role, in a few words each, such as "Approval flow Orders". */
    List<String> roleReferences(UUID organizationId, String roleCode);
}
