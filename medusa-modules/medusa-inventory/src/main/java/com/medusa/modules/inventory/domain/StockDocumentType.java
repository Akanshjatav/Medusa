package com.medusa.modules.inventory.domain;

/** What a stock document does. */
public enum StockDocumentType {

    /** Stock arrives; every line adds. */
    RECEIPT,

    /** Stock leaves; every line removes. */
    ISSUE,

    /** A correction of on-hand stock; each line adds or removes. */
    ADJUSTMENT,

    /** Undoes one posted document completely, with every line in the opposite direction. */
    REVERSAL;

    /** The direction every line must have, or null when each line chooses. */
    public StockDirection fixedDirection() {
        return switch (this) {
            case RECEIPT -> StockDirection.IN;
            case ISSUE -> StockDirection.OUT;
            case ADJUSTMENT, REVERSAL -> null;
        };
    }
}
