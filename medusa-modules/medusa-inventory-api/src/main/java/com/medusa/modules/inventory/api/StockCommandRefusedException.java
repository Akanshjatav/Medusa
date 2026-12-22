package com.medusa.modules.inventory.api;

/** Inventory refused a stock command and posted nothing. The message is safe to show to people. */
public class StockCommandRefusedException extends RuntimeException {

    public enum Reason {
        /** The content breaks a rule: a missing, inactive or unknown warehouse, product or unit, or a bad quantity. */
        NOT_ALLOWED,
        /** There is not enough available stock; the message names the product. */
        NOT_ENOUGH_STOCK,
        /** The key was used before with different content. */
        KEY_REUSED
    }

    private final Reason reason;

    public StockCommandRefusedException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
