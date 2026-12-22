import { FrontendModuleManifest } from '../../core/modules/frontend-module';

/** The pages of medusa-modules/medusa-sales. The IDs and keys are those in SalesModule there. */
export const SALES_MODULE: FrontendModuleManifest = {
  moduleId: 'medusa-sales',
  routes: [
    {
      routeKey: 'sales.customers',
      path: 'sales/customers',
      title: 'Customers',
      loadChildren: () => [
        { path: '', loadComponent: () => import('./customers').then((m) => m.Customers) },
        { path: 'new', loadComponent: () => import('./customer-form').then((m) => m.CustomerForm) },
        {
          path: ':id',
          loadComponent: () => import('./customer-detail').then((m) => m.CustomerDetail),
        },
        {
          path: ':id/edit',
          loadComponent: () => import('./customer-form').then((m) => m.CustomerForm),
        },
      ],
    },
  ],
};
