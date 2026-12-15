package com.medusa.core.modules.entity;

public enum RegistrationStatus {
    /** The module is part of the running build. */
    REGISTERED,
    /** The module was registered before, but the running build does not contain it. */
    MISSING
}
