package com.medusa.core.modules;

/** A compiled module breaks the platform's rules. This is a programming error in the module. */
public class InvalidModuleException extends RuntimeException {

    public InvalidModuleException(String message) {
        super(message);
    }
}
