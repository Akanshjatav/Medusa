package com.medusa.core.modules.entity;

import com.medusa.core.common.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "module_dependencies")
public class RegisteredModuleDependency extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "module_id", nullable = false, updatable = false)
    private RegisteredModule module;

    @Column(nullable = false, updatable = false)
    private String dependsOnModuleId;

    protected RegisteredModuleDependency() {
    }

    public RegisteredModuleDependency(RegisteredModule module, String dependsOnModuleId) {
        this.module = module;
        this.dependsOnModuleId = dependsOnModuleId;
    }

    public RegisteredModule getModule() {
        return module;
    }

    public String getDependsOnModuleId() {
        return dependsOnModuleId;
    }
}
