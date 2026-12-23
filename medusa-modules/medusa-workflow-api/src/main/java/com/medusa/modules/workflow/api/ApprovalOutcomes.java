package com.medusa.modules.workflow.api;

/**
 * Implemented by a module, as a bean, to act when an approval of one of its records is decided. It
 * is called in the decision's transaction: when it refuses by throwing, the decision is not saved,
 * so the record and its approval always agree. It runs the module's own command, with the module's
 * own checks; a flow can never change a record in a way the module would refuse.
 */
public interface ApprovalOutcomes {

    /** The {@link WorkflowSubject} key this bean acts for. */
    String subjectType();

    /** Called once, when the last step needed is approved. */
    void approved(ApprovalOutcome outcome);

    /** Called once, when a step is rejected. */
    void rejected(ApprovalOutcome outcome);
}
