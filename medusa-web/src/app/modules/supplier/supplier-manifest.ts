import { FrontendModuleManifest } from '../../core/modules/frontend-module';

/** The pages of medusa-modules/medusa-supplier. The IDs and keys are those in SupplierModule there. */
export const SUPPLIER_MODULE: FrontendModuleManifest = {
  moduleId: 'medusa-supplier',
  routes: [
    {
      routeKey: 'supplier.suppliers',
      path: 'supplier/suppliers',
      title: 'Suppliers',
      loadChildren: () => [
        { path: '', loadComponent: () => import('./suppliers').then((m) => m.Suppliers) },
        { path: 'new', loadComponent: () => import('./supplier-form').then((m) => m.SupplierForm) },
        {
          path: ':id',
          loadComponent: () => import('./supplier-detail').then((m) => m.SupplierDetail),
        },
        {
          path: ':id/edit',
          loadComponent: () => import('./supplier-form').then((m) => m.SupplierForm),
        },
      ],
    },
    {
      routeKey: 'supplier.categories',
      path: 'supplier/categories',
      title: 'Supplier categories',
      loadChildren: () => [
        {
          path: '',
          loadComponent: () => import('./categories').then((m) => m.SupplierCategories),
        },
        {
          path: 'new',
          loadComponent: () => import('./category-form').then((m) => m.SupplierCategoryForm),
        },
        {
          path: ':id',
          loadComponent: () => import('./category-detail').then((m) => m.SupplierCategoryDetail),
        },
        {
          path: ':id/edit',
          loadComponent: () => import('./category-form').then((m) => m.SupplierCategoryForm),
        },
      ],
    },
  ],
  panels: [
    {
      slot: 'inventory.product',
      routeKey: 'supplier.suppliers',
      load: () => import('./product-suppliers').then((m) => m.ProductSuppliers),
    },
  ],
};
