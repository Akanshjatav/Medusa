package com.medusa.modules.inventory.domain;

/** A quantity or conversion factor that its unit does not allow. The message is safe to show. */
public class QuantityNotAllowedException extends RuntimeException {

    public QuantityNotAllowedException(String message) {
        super(message);
    }
}
