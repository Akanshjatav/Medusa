package com.medusa.core.modules;

import java.util.Optional;

/**
 * A reason why a module cannot be activated that another feature knows about. Features implement
 * this as a Spring bean, so the module lifecycle does not depend on them.
 */
public interface ActivationCheck {

    /** Empty when nothing is in the way. */
    Optional<Problem> check(ModuleDeclaration module);

    /**
     * @param code stable error code
     * @param message sentence for the administrator
     */
    record Problem(String code, String message) {
    }
}
