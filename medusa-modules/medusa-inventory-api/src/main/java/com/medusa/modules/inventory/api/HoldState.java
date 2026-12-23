package com.medusa.modules.inventory.api;

/** Why held stock may not be used (decision 44). */
public enum HoldState {
    /** Waiting for inspection, such as returned or newly received goods. */
    INSPECTION,
    /** Blocked, such as damaged goods or stock under a recall. */
    BLOCKED
}
