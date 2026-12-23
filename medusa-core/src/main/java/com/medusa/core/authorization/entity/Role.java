package com.medusa.core.authorization.entity;

import com.medusa.core.common.persistence.UpdatableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

/**
 * A set of permissions given to people. A role belongs to one organization; a role without one is
 * built in and shared, and cannot be changed through the API (decision 55). The code never changes.
 */
@Entity
@Table(name = "roles")
public class Role extends UpdatableEntity {

    @Column(nullable = false, updatable = false)
    private String code;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String description;

    @Column(name = "organization_id", updatable = false)
    private UUID organizationId;

    protected Role() {
    }

    /** A built-in role, shared by every organization. */
    public Role(String code, String name, String description) {
        this(code, name, description, null);
    }

    public Role(String code, String name, String description, UUID organizationId) {
        this.code = code;
        this.name = name;
        this.description = description;
        this.organizationId = organizationId;
    }

    public void rename(String name, String description) {
        this.name = name;
        this.description = description;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    /** The owning organization, or null for a built-in role. */
    public UUID getOrganizationId() {
        return organizationId;
    }

    public boolean isBuiltIn() {
        return organizationId == null;
    }

    /** Whether people of the organization can be given this role. */
    public boolean isAvailableTo(UUID organization) {
        return organizationId == null || organizationId.equals(organization);
    }
}
