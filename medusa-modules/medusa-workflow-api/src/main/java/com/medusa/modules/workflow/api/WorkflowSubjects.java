package com.medusa.modules.workflow.api;

import java.util.List;

/** Implemented by a module, as a bean, to name the kinds of its records that flows can approve. */
public interface WorkflowSubjects {

    List<WorkflowSubject> workflowSubjects();
}
