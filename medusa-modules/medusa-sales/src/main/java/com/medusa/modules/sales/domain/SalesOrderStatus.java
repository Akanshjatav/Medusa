package com.medusa.modules.sales.domain;

/** Stored by name; never rename a value. */
public enum SalesOrderStatus {
    /** Can be changed; reserves nothing. */
    DRAFT,
    /** Stock is reserved for it, wholly or in part. */
    CONFIRMED,
    /** Some goods were dispatched (Step 4). */
    PARTLY_DISPATCHED,
    /** Everything was dispatched (Step 4). */
    DISPATCHED,
    /** Nothing more will be dispatched; what was still reserved was given back (Step 4). */
    CLOSED,
    /** Nothing was dispatched and nothing is reserved. */
    CANCELLED
}
