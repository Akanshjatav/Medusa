package com.medusa.modules.workflow.api;

/** Where an approval of a record stands. */
public enum ApprovalStatus {
    /** Waiting for decisions. */
    RUNNING,
    APPROVED,
    REJECTED,
    /** Taken back before it was decided. */
    CANCELLED
}
