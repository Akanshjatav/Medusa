import { FrontendModuleManifest } from '../../core/modules/frontend-module';

/** The pages of medusa-modules/medusa-planning. The IDs and keys are those in PlanningModule there. */
export const PLANNING_MODULE: FrontendModuleManifest = {
  moduleId: 'medusa-planning',
  routes: [
    {
      routeKey: 'planning.suggestions',
      path: 'planning/suggestions',
      title: 'Reorder suggestions',
      loadChildren: () => [
        {
          path: '',
          loadComponent: () => import('./suggestions').then((m) => m.ReorderSuggestions),
        },
      ],
    },
    {
      routeKey: 'planning.plans',
      path: 'planning/plans',
      title: 'Stock plans',
      loadChildren: () => [
        { path: '', loadComponent: () => import('./plans').then((m) => m.StockPlans) },
      ],
    },
  ],
};
