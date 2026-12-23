package com.medusa.contracts.module;

/**
 * Tells a module whether a platform module is active, for work that is optional: a module that offers
 * a service through its published API asks this before it acts, so callers keep working when it is
 * switched off (decision 45). Since contract version 1.2.
 */
public interface ModuleStatus {

    /** True when the module is part of this build, registered and active. */
    boolean isActive(String moduleId);
}
