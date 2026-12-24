import { FrontendModuleManifest } from '../../core/modules/frontend-module';

/** The pages of medusa-modules/medusa-reports. The IDs and keys are those in ReportsModule there. */
export const REPORTS_MODULE: FrontendModuleManifest = {
  moduleId: 'medusa-reports',
  routes: [
    {
      routeKey: 'reports.stock',
      path: 'reports/stock',
      title: 'Stock on hand',
      loadChildren: () => [
        { path: '', loadComponent: () => import('./stock-report').then((m) => m.StockReportPage) },
      ],
    },
    {
      routeKey: 'reports.movements',
      path: 'reports/movements',
      title: 'Stock movements',
      loadChildren: () => [
        {
          path: '',
          loadComponent: () => import('./movements-report').then((m) => m.MovementsReportPage),
        },
      ],
    },
    {
      routeKey: 'reports.purchases',
      path: 'reports/purchases',
      title: 'Purchase spend',
      loadChildren: () => [
        {
          path: '',
          loadComponent: () => import('./purchases-report').then((m) => m.PurchasesReportPage),
        },
      ],
    },
    {
      routeKey: 'reports.sales',
      path: 'reports/sales',
      title: 'Sales quantities',
      loadChildren: () => [
        { path: '', loadComponent: () => import('./sales-report').then((m) => m.SalesReportPage) },
      ],
    },
  ],
};
