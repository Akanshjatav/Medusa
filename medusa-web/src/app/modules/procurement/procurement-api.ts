import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { APP_CONFIG } from '../../core/config/app-config';
import { Direction } from '../../core/ui/list-query';

// The permissions of ProcurementModule in the backend.
export const READ_PROCUREMENT = 'procurement.order.read';
export const REQUEST_PURCHASES = 'procurement.requisition.manage';
export const MANAGE_ORDERS = 'procurement.order.manage';
export const APPROVE_PURCHASES = 'procurement.order.approve';
export const RECEIVE_GOODS = 'procurement.receipt.post';

/** Where the pages live, as registered in the manifest. */
export const REQUISITIONS_URL = '/apps/procurement/requisitions';
export const ORDERS_URL = '/apps/procurement/orders';
export const RECEIPTS_URL = '/apps/procurement/receipts';
/** Pages of other modules that these pages link to. */
export const PRODUCT_URL = '/apps/inventory/products';
export const SUPPLIER_URL = '/apps/supplier/suppliers';
export const STOCK_DOCUMENT_URL = '/apps/inventory/stock-documents';

export interface Page<T> {
  readonly items: readonly T[];
  readonly page: number;
  readonly size: number;
  readonly totalItems: number;
}

export interface ListQuery<S extends string> {
  readonly page: number;
  readonly size: number;
  readonly search: string;
  readonly sort: S;
  readonly direction: Direction;
}

/** A record of another module. Code and name are null when it can no longer be read. */
export interface Reference {
  readonly id: string;
  readonly code: string | null;
  readonly name: string | null;
  readonly active?: boolean;
}

export type RequisitionStatus =
  'DRAFT' | 'SUBMITTED' | 'APPROVED' | 'REJECTED' | 'ORDERED' | 'CANCELLED';
export type OrderStatus =
  | 'DRAFT'
  | 'SUBMITTED'
  | 'APPROVED'
  | 'REJECTED'
  | 'ORDERED'
  | 'PARTLY_RECEIVED'
  | 'RECEIVED'
  | 'CLOSED'
  | 'CANCELLED';
export type ReceiptStatus = 'DRAFT' | 'POSTED' | 'CANCELLED';

export const REQUISITION_STATUSES: readonly RequisitionStatus[] = [
  'DRAFT',
  'SUBMITTED',
  'APPROVED',
  'REJECTED',
  'ORDERED',
  'CANCELLED',
];
export const ORDER_STATUSES: readonly OrderStatus[] = [
  'DRAFT',
  'SUBMITTED',
  'APPROVED',
  'REJECTED',
  'ORDERED',
  'PARTLY_RECEIVED',
  'RECEIVED',
  'CLOSED',
  'CANCELLED',
];
export const RECEIPT_STATUSES: readonly ReceiptStatus[] = ['DRAFT', 'POSTED', 'CANCELLED'];

export const REQUISITION_SORTS = ['number', 'status', 'neededBy', 'createdAt'] as const;
export type RequisitionSort = (typeof REQUISITION_SORTS)[number];
export const ORDER_SORTS = ['number', 'status', 'expectedOn', 'createdAt'] as const;
export type OrderSort = (typeof ORDER_SORTS)[number];
export const RECEIPT_SORTS = ['number', 'status', 'postingDate', 'createdAt'] as const;
export type ReceiptSort = (typeof RECEIPT_SORTS)[number];

/** Who did something and when; null until it happened. */
interface Decided {
  readonly createdAt: string;
  readonly updatedAt: string;
  readonly createdBy: string;
  readonly submittedAt: string | null;
  readonly submittedBy: string | null;
  readonly decidedAt: string | null;
  readonly decidedBy: string | null;
  readonly decisionNote: string | null;
}

export interface RequisitionListItem {
  readonly id: string;
  readonly number: string;
  readonly status: RequisitionStatus;
  readonly warehouse: Reference;
  readonly neededBy: string | null;
  readonly lineCount: number;
  readonly createdAt: string;
  readonly createdBy: string;
}

export interface RequisitionLine {
  readonly lineNumber: number;
  readonly product: Reference;
  readonly unit: Reference;
  readonly quantity: number;
  readonly note: string | null;
}

export interface Requisition extends Decided {
  readonly id: string;
  readonly number: string;
  readonly status: RequisitionStatus;
  readonly warehouse: Reference;
  readonly neededBy: string | null;
  readonly note: string | null;
  readonly lines: readonly RequisitionLine[];
  readonly purchaseOrder: {
    readonly id: string;
    readonly number: string;
    readonly status: OrderStatus;
  } | null;
}

export interface OrderListItem {
  readonly id: string;
  readonly number: string;
  readonly status: OrderStatus;
  readonly supplier: Reference;
  readonly warehouse: Reference;
  readonly currency: string;
  readonly total: number | null;
  readonly expectedOn: string | null;
  readonly supplierReference: string | null;
  readonly createdAt: string;
  readonly createdBy: string;
}

export interface OrderLine {
  readonly lineNumber: number;
  readonly product: Reference;
  readonly unit: Reference;
  readonly quantity: number;
  readonly unitPrice: number | null;
  readonly lineTotal: number | null;
  readonly receivedQuantity: number;
  readonly note: string | null;
}

export interface Order extends Decided {
  readonly id: string;
  readonly number: string;
  readonly status: OrderStatus;
  readonly supplier: Reference;
  readonly warehouse: Reference;
  readonly currency: string;
  readonly total: number | null;
  readonly expectedOn: string | null;
  readonly supplierReference: string | null;
  readonly note: string | null;
  readonly requisition: {
    readonly id: string;
    readonly number: string;
    readonly status: RequisitionStatus;
  } | null;
  readonly lines: readonly OrderLine[];
  readonly orderedAt: string | null;
  readonly orderedBy: string | null;
  readonly closedAt: string | null;
  readonly closedBy: string | null;
}

export interface OrderReference {
  readonly id: string;
  readonly number: string;
  readonly status: OrderStatus;
}

export interface ReceiptListItem {
  readonly id: string;
  readonly number: string;
  readonly status: ReceiptStatus;
  readonly purchaseOrder: OrderReference;
  readonly supplier: Reference;
  readonly warehouse: Reference;
  readonly deliveryNote: string | null;
  readonly lineCount: number;
  readonly createdAt: string;
  readonly createdBy: string;
  readonly postingDate: string | null;
}

export interface ReceiptLine {
  readonly lineNumber: number;
  /** The order's line number. */
  readonly orderLine: number;
  readonly product: Reference;
  readonly unit: Reference;
  readonly quantity: number;
  readonly ordered: number;
  /** Of the order line by all posted receipts. */
  readonly received: number;
}

export interface Receipt {
  readonly id: string;
  readonly number: string;
  readonly status: ReceiptStatus;
  readonly purchaseOrder: OrderReference;
  readonly supplier: Reference;
  readonly warehouse: Reference;
  readonly deliveryNote: string | null;
  readonly note: string | null;
  readonly lines: readonly ReceiptLine[];
  readonly createdAt: string;
  readonly updatedAt: string;
  readonly createdBy: string;
  readonly postedAt: string | null;
  readonly postedBy: string | null;
  readonly postingDate: string | null;
  readonly stockDocumentId: string | null;
}

export interface LineChanges {
  readonly productId: string;
  readonly unitId: string;
  /** As typed, so no decimals are lost. */
  readonly quantity: string;
  readonly note: string;
}

export interface RequisitionChanges {
  readonly warehouseId: string;
  readonly neededBy: string | null;
  readonly note: string;
  readonly lines: readonly LineChanges[];
}

export interface OrderChanges {
  readonly supplierId: string;
  readonly warehouseId: string;
  /** Null for the organization's default currency. */
  readonly currency: string | null;
  readonly expectedOn: string | null;
  readonly supplierReference: string;
  readonly note: string;
  readonly lines: readonly (LineChanges & { readonly unitPrice: string | null })[];
}

export interface ReceiptChanges {
  readonly deliveryNote: string;
  readonly note: string;
  readonly lines: readonly { readonly orderLine: number; readonly quantity: string }[];
}

export interface RequisitionQuery extends ListQuery<RequisitionSort> {
  readonly status?: RequisitionStatus;
}

export interface OrderQuery extends ListQuery<OrderSort> {
  readonly status?: OrderStatus;
  readonly supplier: string;
}

export interface ReceiptQuery extends ListQuery<ReceiptSort> {
  readonly status?: ReceiptStatus;
  readonly order: string;
}

export interface ProductChoice {
  readonly id: string;
  readonly code: string;
  readonly name: string;
}

export interface ProductUnits {
  readonly id: string;
  readonly baseUnit: Reference;
  readonly units: readonly { readonly unit: Reference; readonly factor: number }[];
}

export type RequisitionAction = 'submit' | 'approve' | 'reject' | 'reopen' | 'cancel';
export type OrderAction = RequisitionAction | 'order' | 'close';

const OPTIONS = { page: 0, size: 100, sort: 'code', direction: 'asc', active: true } as const;

/** Requisitions, purchase orders and goods receipts of the logged-in user's organization. */
@Injectable({ providedIn: 'root' })
export class ProcurementApi {
  private readonly http = inject(HttpClient);
  private readonly base = inject(APP_CONFIG).apiBaseUrl;
  private readonly url = `${this.base}/api/v1/procurement`;

  requisitions({ status, ...query }: RequisitionQuery): Promise<Page<RequisitionListItem>> {
    return this.list('requisitions', query, status ? { status } : {});
  }

  requisition(id: string): Promise<Requisition> {
    return this.get(this.at('requisitions', id));
  }

  createRequisition(changes: RequisitionChanges): Promise<Requisition> {
    return firstValueFrom(this.http.post<Requisition>(`${this.url}/requisitions`, changes));
  }

  updateRequisition(id: string, changes: RequisitionChanges): Promise<Requisition> {
    return firstValueFrom(this.http.put<Requisition>(this.at('requisitions', id), changes));
  }

  changeRequisition(id: string, action: RequisitionAction, note?: string): Promise<Requisition> {
    return this.act(this.at('requisitions', id), action, note);
  }

  /** A draft purchase order of an approved requisition. */
  orderRequisition(id: string, supplierId: string): Promise<Order> {
    return firstValueFrom(
      this.http.post<Order>(`${this.at('requisitions', id)}/order`, { supplierId }),
    );
  }

  orders({ status, supplier, ...query }: OrderQuery): Promise<Page<OrderListItem>> {
    return this.list('purchase-orders', query, {
      ...(status ? { status } : {}),
      ...(supplier ? { supplierId: supplier } : {}),
    });
  }

  order(id: string): Promise<Order> {
    return this.get(this.at('purchase-orders', id));
  }

  createOrder(changes: OrderChanges): Promise<Order> {
    return firstValueFrom(this.http.post<Order>(`${this.url}/purchase-orders`, changes));
  }

  updateOrder(id: string, changes: OrderChanges): Promise<Order> {
    return firstValueFrom(this.http.put<Order>(this.at('purchase-orders', id), changes));
  }

  changeOrder(id: string, action: OrderAction, note?: string): Promise<Order> {
    return this.act(this.at('purchase-orders', id), action, note);
  }

  receipts({ status, order, ...query }: ReceiptQuery): Promise<Page<ReceiptListItem>> {
    return this.list('goods-receipts', query, {
      ...(status ? { status } : {}),
      ...(order ? { purchaseOrderId: order } : {}),
    });
  }

  /** All receipts of an order, newest first. */
  async receiptsOf(orderId: string): Promise<readonly ReceiptListItem[]> {
    const query = { page: 0, size: 100, search: '', sort: 'createdAt', direction: 'desc' } as const;
    return (await this.receipts({ ...query, order: orderId })).items;
  }

  receipt(id: string): Promise<Receipt> {
    return this.get(this.at('goods-receipts', id));
  }

  createReceipt(orderId: string, changes: ReceiptChanges): Promise<Receipt> {
    return firstValueFrom(
      this.http.post<Receipt>(`${this.at('purchase-orders', orderId)}/receipts`, changes),
    );
  }

  updateReceipt(id: string, changes: ReceiptChanges): Promise<Receipt> {
    return firstValueFrom(this.http.put<Receipt>(this.at('goods-receipts', id), changes));
  }

  /** Posting a posted receipt returns it unchanged, so this is safe to repeat. */
  changeReceipt(id: string, action: 'post' | 'cancel'): Promise<Receipt> {
    return firstValueFrom(
      this.http.post<Receipt>(`${this.at('goods-receipts', id)}/${action}`, null),
    );
  }

  /** Active suppliers by code, for choice lists; needs Supplier's read permission. */
  async supplierOptions(): Promise<readonly Reference[]> {
    const page = await firstValueFrom(
      this.http.get<Page<Reference>>(`${this.base}/api/v1/supplier/suppliers`, { params: OPTIONS }),
    );
    return page.items;
  }

  /** Active warehouses by code; needs Warehouse's read permission. */
  async warehouseOptions(): Promise<readonly Reference[]> {
    const page = await firstValueFrom(
      this.http.get<Page<Reference>>(`${this.base}/api/v1/warehouse/warehouses`, {
        params: OPTIONS,
      }),
    );
    return page.items;
  }

  /** Active products of Inventory whose code or name contains the text. */
  findProducts(search: string): Promise<Page<ProductChoice>> {
    const params = { page: 0, size: 20, sort: 'code', direction: 'asc', active: true, search };
    return firstValueFrom(
      this.http.get<Page<ProductChoice>>(`${this.base}/api/v1/inventory/products`, { params }),
    );
  }

  /** The units a product may be counted in, from Inventory. */
  productUnits(productId: string): Promise<ProductUnits> {
    return this.get(`${this.base}/api/v1/inventory/products/${encodeURIComponent(productId)}`);
  }

  /** The unit a supplier usually sells a product in, if Supplier knows one. */
  async purchaseUnit(supplierId: string, productId: string): Promise<string | undefined> {
    const rows = await firstValueFrom(
      this.http.get<{ supplier: Reference; purchaseUnit: Reference | null }[]>(
        `${this.base}/api/v1/supplier/product-suppliers`,
        { params: { productId } },
      ),
    );
    return rows.find((row) => row.supplier.id === supplierId)?.purchaseUnit?.id;
  }

  private act<T>(at: string, action: string, note?: string): Promise<T> {
    const body = action === 'approve' || action === 'reject' ? { note: note ?? null } : null;
    return firstValueFrom(this.http.post<T>(`${at}/${action}`, body));
  }

  private get<T>(at: string): Promise<T> {
    return firstValueFrom(this.http.get<T>(at));
  }

  private list<T>(
    path: string,
    { page, size, search, sort, direction }: ListQuery<string>,
    extra: Record<string, string>,
  ): Promise<Page<T>> {
    const params = { page, size, sort, direction, ...(search ? { search } : {}), ...extra };
    return firstValueFrom(this.http.get<Page<T>>(`${this.url}/${path}`, { params }));
  }

  private at(path: string, id: string): string {
    return `${this.url}/${path}/${encodeURIComponent(id)}`;
  }
}
