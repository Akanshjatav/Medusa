package com.medusa.modules.supplier.api;

import java.util.UUID;

/** A command named a supplier it may not use. The consumer decides which answer to give. */
public class SupplierNotUsableException extends RuntimeException {

    public enum Reason {
        /** Does not exist, or belongs to another organization. */
        NOT_FOUND,
        INACTIVE
    }

    private final UUID supplierId;
    private final Reason reason;

    public SupplierNotUsableException(UUID supplierId, Reason reason) {
        super(reason == Reason.INACTIVE ? "The supplier is inactive." : "There is no such supplier.");
        this.supplierId = supplierId;
        this.reason = reason;
    }

    public UUID supplierId() {
        return supplierId;
    }

    public Reason reason() {
        return reason;
    }
}
