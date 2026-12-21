import { FrontendModuleManifest } from '../../core/modules/frontend-module';

/** The pages of medusa-modules/medusa-warehouse. The IDs and keys are those in WarehouseModule there. */
export const WAREHOUSE_MODULE: FrontendModuleManifest = {
  moduleId: 'medusa-warehouse',
  routes: [
    {
      routeKey: 'warehouse.warehouses',
      path: 'warehouse/warehouses',
      title: 'Warehouses',
      loadChildren: () => [
        { path: '', loadComponent: () => import('./warehouses').then((m) => m.Warehouses) },
        {
          path: 'new',
          loadComponent: () => import('./warehouse-form').then((m) => m.WarehouseForm),
        },
        {
          path: ':id',
          loadComponent: () => import('./warehouse-detail').then((m) => m.WarehouseDetail),
        },
        {
          path: ':id/edit',
          loadComponent: () => import('./warehouse-form').then((m) => m.WarehouseForm),
        },
      ],
    },
  ],
};
