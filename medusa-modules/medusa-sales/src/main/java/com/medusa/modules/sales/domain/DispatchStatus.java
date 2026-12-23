package com.medusa.modules.sales.domain;

/** Stored by name; never rename a value. */
public enum DispatchStatus {
    /** Can be changed; issues nothing. */
    DRAFT,
    /** The stock was issued; never changes again. */
    POSTED,
    /** Dropped while a draft. */
    CANCELLED
}
