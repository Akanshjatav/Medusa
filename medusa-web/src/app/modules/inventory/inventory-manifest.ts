import { FrontendModuleManifest } from '../../core/modules/frontend-module';

/** The pages of medusa-modules/medusa-inventory. The IDs and keys are those in InventoryModule there. */
export const INVENTORY_MODULE: FrontendModuleManifest = {
  moduleId: 'medusa-inventory',
  routes: [
    {
      routeKey: 'inventory.products',
      path: 'inventory/products',
      title: 'Products',
      loadChildren: () => [
        { path: '', loadComponent: () => import('./products').then((m) => m.Products) },
        { path: 'new', loadComponent: () => import('./product-form').then((m) => m.ProductForm) },
        {
          path: ':id',
          loadComponent: () => import('./product-detail').then((m) => m.ProductDetail),
        },
        {
          path: ':id/edit',
          loadComponent: () => import('./product-form').then((m) => m.ProductForm),
        },
      ],
    },
    {
      routeKey: 'inventory.categories',
      path: 'inventory/categories',
      title: 'Categories',
      loadChildren: () => [
        { path: '', loadComponent: () => import('./categories').then((m) => m.Categories) },
        {
          path: 'new',
          loadComponent: () => import('./category-form').then((m) => m.CategoryForm),
        },
        {
          path: ':id',
          loadComponent: () => import('./category-detail').then((m) => m.CategoryDetail),
        },
        {
          path: ':id/edit',
          loadComponent: () => import('./category-form').then((m) => m.CategoryForm),
        },
      ],
    },
    {
      routeKey: 'inventory.units',
      path: 'inventory/units',
      title: 'Units of measure',
      loadChildren: () => [
        { path: '', loadComponent: () => import('./units').then((m) => m.Units) },
        { path: 'new', loadComponent: () => import('./unit-form').then((m) => m.UnitForm) },
        { path: ':id', loadComponent: () => import('./unit-detail').then((m) => m.UnitDetail) },
        {
          path: ':id/edit',
          loadComponent: () => import('./unit-form').then((m) => m.UnitForm),
        },
      ],
    },
    {
      routeKey: 'inventory.stock',
      path: 'inventory/stock',
      title: 'Stock',
      loadChildren: () => [
        { path: '', loadComponent: () => import('./stock').then((m) => m.Stock) },
        ...(['receive', 'issue', 'adjust'] as const).map((command) => ({
          path: command,
          data: { command },
          loadComponent: () => import('./stock-form').then((m) => m.StockForm),
        })),
      ],
    },
    {
      routeKey: 'inventory.stock-documents',
      path: 'inventory/stock-documents',
      title: 'Stock documents',
      loadChildren: () => [
        {
          path: '',
          loadComponent: () => import('./stock-documents').then((m) => m.StockDocuments),
        },
        {
          path: ':id',
          loadComponent: () => import('./stock-document').then((m) => m.StockDocumentDetail),
        },
        {
          path: ':id/reverse',
          loadComponent: () => import('./stock-reverse').then((m) => m.StockReverse),
        },
      ],
    },
    {
      routeKey: 'inventory.movements',
      path: 'inventory/movements',
      title: 'Movements',
      loadChildren: () => [
        { path: '', loadComponent: () => import('./movements').then((m) => m.Movements) },
      ],
    },
    {
      routeKey: 'inventory.stock-check',
      path: 'inventory/stock-check',
      title: 'Stock check',
      loadChildren: () => [
        { path: '', loadComponent: () => import('./stock-check').then((m) => m.StockCheck) },
      ],
    },
  ],
};
