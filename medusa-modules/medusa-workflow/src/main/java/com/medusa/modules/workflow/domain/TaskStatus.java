package com.medusa.modules.workflow.domain;

public enum TaskStatus {
    OPEN,
    APPROVED,
    REJECTED,
    /** No longer needed: its step or the approval was decided without it. */
    CLOSED,
    /** Not decided by its due time; its step went to someone else. */
    ESCALATED
}
