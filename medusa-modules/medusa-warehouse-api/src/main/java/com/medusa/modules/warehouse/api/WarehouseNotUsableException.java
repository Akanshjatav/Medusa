package com.medusa.modules.warehouse.api;

import java.util.UUID;

/** A command named a warehouse it may not use. The consumer decides which answer to give. */
public class WarehouseNotUsableException extends RuntimeException {

    public enum Reason {
        /** Does not exist, or belongs to another organization. */
        NOT_FOUND,
        INACTIVE
    }

    private final UUID warehouseId;
    private final Reason reason;

    public WarehouseNotUsableException(UUID warehouseId, Reason reason) {
        super(reason == Reason.INACTIVE ? "The warehouse is inactive." : "There is no such warehouse.");
        this.warehouseId = warehouseId;
        this.reason = reason;
    }

    public UUID warehouseId() {
        return warehouseId;
    }

    public Reason reason() {
        return reason;
    }
}
