import { FrontendModuleManifest } from '../../core/modules/frontend-module';

/** The pages of medusa-modules/medusa-workflow. The IDs and keys are those in WorkflowModule there. */
export const WORKFLOW_MODULE: FrontendModuleManifest = {
  moduleId: 'medusa-workflow',
  routes: [
    {
      routeKey: 'workflow.tasks',
      path: 'workflow/tasks',
      title: 'My tasks',
      loadChildren: () => [
        { path: '', loadComponent: () => import('./tasks').then((m) => m.MyTasks) },
        {
          path: 'approvals/:id',
          loadComponent: () => import('./approval-detail').then((m) => m.ApprovalDetail),
        },
      ],
    },
    {
      routeKey: 'workflow.flows',
      path: 'workflow/flows',
      title: 'Approval flows',
      loadChildren: () => [
        { path: '', loadComponent: () => import('./flows').then((m) => m.ApprovalFlows) },
        { path: ':id', loadComponent: () => import('./flow-editor').then((m) => m.FlowEditor) },
      ],
    },
  ],
  panels: [
    {
      slot: 'procurement.purchase-order',
      routeKey: 'workflow.tasks',
      load: () => import('./approval-panel').then((m) => m.OrderApprovalPanel),
    },
  ],
};
