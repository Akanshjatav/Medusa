package com.medusa.modules.workflow.flow;

/** What happens when a step's due time passes without its decisions. */
public enum OverdueAction {
    /** The step's open tasks go to one other assignee, whose approval then approves the step. */
    ESCALATE,
    /** The approval ends rejected. */
    REJECT
}
