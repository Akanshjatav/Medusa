import { FrontendModuleManifest } from '../../core/modules/frontend-module';

const movements = () => import('./movements').then((m) => m.SalesMovements);
const movement = () => import('./movement-detail').then((m) => m.SalesMovementDetail);
const movementForm = () => import('./movement-form').then((m) => m.SalesMovementForm);
const orderForm = () => import('./order-form').then((m) => m.SalesOrderForm);

/** The pages of medusa-modules/medusa-sales. The IDs and keys are those in SalesModule there. */
export const SALES_MODULE: FrontendModuleManifest = {
  moduleId: 'medusa-sales',
  routes: [
    {
      routeKey: 'sales.orders',
      path: 'sales/orders',
      title: 'Sales orders',
      loadChildren: () => [
        { path: '', loadComponent: () => import('./orders').then((m) => m.SalesOrders) },
        { path: 'new', loadComponent: orderForm },
        {
          path: ':id',
          loadComponent: () => import('./order-detail').then((m) => m.SalesOrderDetail),
        },
        { path: ':id/edit', loadComponent: orderForm },
      ],
    },
    {
      routeKey: 'sales.dispatches',
      path: 'sales/dispatches',
      title: 'Dispatches',
      loadChildren: () => [
        { path: '', loadComponent: movements, data: { kind: 'dispatch' } },
        { path: 'new', loadComponent: movementForm, data: { kind: 'dispatch' } },
        { path: ':id', loadComponent: movement, data: { kind: 'dispatch' } },
        { path: ':id/edit', loadComponent: movementForm, data: { kind: 'dispatch' } },
      ],
    },
    {
      routeKey: 'sales.returns',
      path: 'sales/returns',
      title: 'Customer returns',
      loadChildren: () => [
        { path: '', loadComponent: movements, data: { kind: 'return' } },
        { path: 'new', loadComponent: movementForm, data: { kind: 'return' } },
        { path: ':id', loadComponent: movement, data: { kind: 'return' } },
        { path: ':id/edit', loadComponent: movementForm, data: { kind: 'return' } },
      ],
    },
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
