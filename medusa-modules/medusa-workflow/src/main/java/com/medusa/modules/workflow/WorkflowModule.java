package com.medusa.modules.workflow;

import com.medusa.contracts.module.ModuleDescriptor;
import com.medusa.contracts.module.NavigationDefinition;
import com.medusa.contracts.module.PermissionDefinition;
import com.medusa.contracts.module.PlatformContract;
import com.medusa.contracts.module.PlatformModule;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Tells the platform what this module is and what it adds. All keys are permanent. It needs no other
 * module: modules that want approvals name their kinds of records through medusa-workflow-api.
 */
@Component
public class WorkflowModule implements PlatformModule {

    public static final String ID = "medusa-workflow";

    public static final String READ = "workflow.read";
    public static final String MANAGE = "workflow.manage";
    /** Shows My tasks in the menu. Who may decide a task is set by the flow, not by this permission. */
    public static final String TASKS = "workflow.task.decide";

    @Override
    public ModuleDescriptor descriptor() {
        return new ModuleDescriptor(ID, "Workflow",
                "Approval flows: who approves which records, in which order, and on which conditions.", "1.0.0",
                PlatformContract.VERSION);
    }

    @Override
    public List<PermissionDefinition> permissions() {
        return List.of(
                new PermissionDefinition(READ, "View approval flows and their versions"),
                new PermissionDefinition(MANAGE, "Create, change and publish approval flows"),
                new PermissionDefinition(TASKS, "Take part in approvals: see My tasks"));
    }

    @Override
    public List<NavigationDefinition> navigation() {
        return List.of(
                new NavigationDefinition(ID, "workflow.tasks", "My tasks", TASKS),
                new NavigationDefinition(ID, "workflow.flows", "Approval flows", READ));
    }
}
