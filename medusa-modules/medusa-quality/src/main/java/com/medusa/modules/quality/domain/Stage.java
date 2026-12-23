package com.medusa.modules.quality.domain;

/** Where goods of an inspection line are before a decision. */
public enum Stage {
    /** Held in Inventory as INSPECTION, waiting for a decision. */
    WAITING,
    /** Held in Inventory as BLOCKED. */
    BLOCKED
}
