package com.medusa.core.modules.entity;

import com.medusa.contracts.module.ModuleDescriptor;
import com.medusa.core.common.persistence.UpdatableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/** What the platform remembers about a module. A new module starts inactive. */
@Entity
@Table(name = "modules")
public class RegisteredModule extends UpdatableEntity {

    @Column(nullable = false, updatable = false)
    private String moduleId;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String description;

    @Column(nullable = false)
    private String version;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private RegistrationStatus registrationStatus;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ActivationStatus activationStatus;

    protected RegisteredModule() {
    }

    public RegisteredModule(ModuleDescriptor descriptor) {
        this.moduleId = descriptor.id();
        this.activationStatus = ActivationStatus.INACTIVE;
        synchronize(descriptor);
    }

    /** Takes over the details of the installed version. */
    public void synchronize(ModuleDescriptor descriptor) {
        this.name = descriptor.name();
        this.description = descriptor.description();
        this.version = descriptor.version();
        this.registrationStatus = RegistrationStatus.REGISTERED;
    }

    /** Records that the running build no longer contains the module. Its data is kept. */
    public void markMissing() {
        this.registrationStatus = RegistrationStatus.MISSING;
        this.activationStatus = ActivationStatus.INACTIVE;
    }

    public void activate() {
        this.activationStatus = ActivationStatus.ACTIVE;
    }

    public void deactivate() {
        this.activationStatus = ActivationStatus.INACTIVE;
    }

    public boolean isInstalled() {
        return registrationStatus == RegistrationStatus.REGISTERED;
    }

    public boolean isActive() {
        return activationStatus == ActivationStatus.ACTIVE;
    }

    public String getModuleId() {
        return moduleId;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public String getVersion() {
        return version;
    }

    public RegistrationStatus getRegistrationStatus() {
        return registrationStatus;
    }

    public ActivationStatus getActivationStatus() {
        return activationStatus;
    }
}
