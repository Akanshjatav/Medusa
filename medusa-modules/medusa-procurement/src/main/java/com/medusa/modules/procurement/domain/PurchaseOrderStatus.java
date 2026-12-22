package com.medusa.modules.procurement.domain;

/** Where a purchase order stands. Only a draft can be changed, and no status changes stock. */
public enum PurchaseOrderStatus {
    DRAFT,
    /** Waiting for a decision. */
    SUBMITTED,
    /** May be sent to the supplier. */
    APPROVED,
    /** Can go back to draft. */
    REJECTED,
    /** Sent to the supplier; goods may now be received. */
    ORDERED,
    /** Some goods were received (Step 4). */
    PARTLY_RECEIVED,
    /** Everything was received (Step 4). Final. */
    RECEIVED,
    /** Nothing more is expected. Final. */
    CLOSED,
    /** Final. */
    CANCELLED
}
