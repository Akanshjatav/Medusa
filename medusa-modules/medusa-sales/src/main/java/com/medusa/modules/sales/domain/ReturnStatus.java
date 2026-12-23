package com.medusa.modules.sales.domain;

/** Stored by name; never rename a value. */
public enum ReturnStatus {
    /** Can be changed; receives nothing. */
    DRAFT,
    /** The stock was received back; never changes again. */
    POSTED,
    /** Dropped while a draft. */
    CANCELLED
}
