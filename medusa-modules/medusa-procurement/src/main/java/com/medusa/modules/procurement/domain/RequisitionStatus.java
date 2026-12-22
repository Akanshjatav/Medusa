package com.medusa.modules.procurement.domain;

/** Where a purchase requisition stands. Only a draft can be changed. */
public enum RequisitionStatus {
    DRAFT,
    /** Waiting for a decision. */
    SUBMITTED,
    APPROVED,
    /** Can go back to draft. */
    REJECTED,
    /** A purchase order was made from it. Final. */
    ORDERED,
    /** Final. */
    CANCELLED
}
