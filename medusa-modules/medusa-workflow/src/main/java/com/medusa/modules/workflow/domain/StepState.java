package com.medusa.modules.workflow.domain;

/** Where one step of an approval stands. */
public enum StepState {
    /** Its condition did not hold for the record. */
    SKIPPED,
    /** Waiting for decisions now. */
    WAITING,
    APPROVED,
    REJECTED,
    /** Not reached, and now it never will be, or not yet. */
    NOT_REACHED
}
