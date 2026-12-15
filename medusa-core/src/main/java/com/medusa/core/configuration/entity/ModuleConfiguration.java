package com.medusa.core.configuration.entity;

import com.medusa.core.common.persistence.UpdatableEntity;
import com.medusa.core.modules.entity.RegisteredModule;
import com.medusa.core.organizations.entity.Organization;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** A value that an administrator set, for one organization or, without one, for the instance. */
@Entity
@Table(name = "module_configurations")
public class ModuleConfiguration extends UpdatableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "module_id", nullable = false, updatable = false)
    private RegisteredModule module;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "organization_id", updatable = false)
    private Organization organization;

    @Column(name = "configuration_key", nullable = false, updatable = false)
    private String key;

    @Column(nullable = false)
    private String value;

    protected ModuleConfiguration() {
    }

    /** @param organization null for the whole instance */
    public ModuleConfiguration(RegisteredModule module, Organization organization, String key, String value) {
        this.module = module;
        this.organization = organization;
        this.key = key;
        this.value = value;
    }

    public void change(String value) {
        this.value = value;
    }

    public boolean isForOrganization() {
        return organization != null;
    }

    public String getKey() {
        return key;
    }

    public String getValue() {
        return value;
    }
}
