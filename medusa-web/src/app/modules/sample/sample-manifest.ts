import { FrontendModuleManifest } from '../../core/modules/frontend-module';

/** The pages of medusa-modules/medusa-sample. The IDs and keys are those in SampleModule there. */
export const SAMPLE_MODULE: FrontendModuleManifest = {
  moduleId: 'medusa-sample',
  routes: [
    {
      routeKey: 'sample.records',
      path: 'sample/records',
      title: 'Sample records',
      loadChildren: () => [
        { path: '', loadComponent: () => import('./records').then((m) => m.Records) },
        { path: 'new', loadComponent: () => import('./new-record').then((m) => m.NewRecord) },
        { path: ':id', loadComponent: () => import('./record-detail').then((m) => m.RecordDetail) },
      ],
    },
  ],
};
