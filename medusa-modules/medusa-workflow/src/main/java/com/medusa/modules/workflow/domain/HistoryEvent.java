package com.medusa.modules.workflow.domain;

public enum HistoryEvent {
    STARTED,
    /** The step's condition did not hold for the record. */
    STEP_SKIPPED,
    STEP_STARTED,
    TASK_APPROVED,
    TASK_REJECTED,
    STEP_APPROVED,
    /** Its due time passed; it went to the one it escalates to. */
    STEP_ESCALATED,
    /** Its due time passed, which rejects the approval. */
    STEP_TIMED_OUT,
    APPROVED,
    REJECTED,
    CANCELLED
}
