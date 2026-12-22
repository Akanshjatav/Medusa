import { FrontendModuleManifest } from '../../core/modules/frontend-module';

const form = () => import('./purchase-form').then((m) => m.PurchaseForm);
const detail = () => import('./purchase-detail').then((m) => m.PurchaseDetail);

/** The pages of medusa-modules/medusa-procurement. The IDs and keys are those in ProcurementModule there. */
export const PROCUREMENT_MODULE: FrontendModuleManifest = {
  moduleId: 'medusa-procurement',
  routes: [
    {
      routeKey: 'procurement.requisitions',
      path: 'procurement/requisitions',
      title: 'Purchase requisitions',
      loadChildren: () => [
        { path: '', loadComponent: () => import('./requisitions').then((m) => m.Requisitions) },
        { path: 'new', loadComponent: form, data: { kind: 'requisition' } },
        { path: ':id', loadComponent: detail, data: { kind: 'requisition' } },
        { path: ':id/edit', loadComponent: form, data: { kind: 'requisition' } },
      ],
    },
    {
      routeKey: 'procurement.orders',
      path: 'procurement/orders',
      title: 'Purchase orders',
      loadChildren: () => [
        { path: '', loadComponent: () => import('./orders').then((m) => m.PurchaseOrders) },
        { path: 'new', loadComponent: form, data: { kind: 'order' } },
        { path: ':id', loadComponent: detail, data: { kind: 'order' } },
        { path: ':id/edit', loadComponent: form, data: { kind: 'order' } },
      ],
    },
    {
      routeKey: 'procurement.receipts',
      path: 'procurement/receipts',
      title: 'Goods receipts',
      loadChildren: () => [
        { path: '', loadComponent: () => import('./receipts').then((m) => m.GoodsReceipts) },
        { path: 'new', loadComponent: () => import('./receipt-form').then((m) => m.ReceiptForm) },
        {
          path: ':id',
          loadComponent: () => import('./receipt-detail').then((m) => m.ReceiptDetail),
        },
        {
          path: ':id/edit',
          loadComponent: () => import('./receipt-form').then((m) => m.ReceiptForm),
        },
      ],
    },
  ],
};
