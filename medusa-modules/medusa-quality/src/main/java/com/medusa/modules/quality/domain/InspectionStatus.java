package com.medusa.modules.quality.domain;

/** Where an inspection stands, worked out from its lines. */
public enum InspectionStatus {
    /** Some goods still wait for a decision. */
    OPEN,
    /** Nothing waits, but some goods are blocked. */
    BLOCKED,
    /** Every good was released or scrapped. */
    DONE
}
