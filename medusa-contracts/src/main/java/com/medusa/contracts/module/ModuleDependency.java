package com.medusa.contracts.module;

/**
 * Another module this one cannot work without.
 *
 * @param moduleId identifier of the other module
 */
public record ModuleDependency(String moduleId) {

    public ModuleDependency {
        Definitions.requireModuleId(moduleId, "dependency module id");
    }
}
