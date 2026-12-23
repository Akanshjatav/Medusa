package com.medusa.modules.workflow.flow;

/** How many of a step's assignees must approve. */
public enum Approval {
    /** One approval from any assignee is enough. */
    ANY,
    /** Every assignee must approve: each user named, and one member of each role named. */
    ALL
}
