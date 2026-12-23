import { FrontendModuleManifest } from '../../core/modules/frontend-module';

/** The pages of medusa-modules/medusa-quality. The IDs and keys are those in QualityModule there. */
export const QUALITY_MODULE: FrontendModuleManifest = {
  moduleId: 'medusa-quality',
  routes: [
    {
      routeKey: 'quality.inspections',
      path: 'quality/inspections',
      title: 'Inspections',
      loadChildren: () => [
        { path: '', loadComponent: () => import('./inspections').then((m) => m.Inspections) },
        {
          path: ':id',
          loadComponent: () => import('./inspection-detail').then((m) => m.InspectionDetail),
        },
      ],
    },
    {
      routeKey: 'quality.rules',
      path: 'quality/rules',
      title: 'Inspected on receipt',
      loadChildren: () => [
        { path: '', loadComponent: () => import('./rules').then((m) => m.InspectionRules) },
      ],
    },
    {
      routeKey: 'quality.recalls',
      path: 'quality/recalls',
      title: 'Recalls',
      loadChildren: () => [
        { path: '', loadComponent: () => import('./recalls').then((m) => m.Recalls) },
        { path: 'new', loadComponent: () => import('./recall-form').then((m) => m.RecallForm) },
        { path: ':id', loadComponent: () => import('./recall-detail').then((m) => m.RecallDetail) },
      ],
    },
  ],
};
