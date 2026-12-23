import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { APP_CONFIG } from '../../core/config/app-config';
import { Direction } from '../../core/ui/list-query';
import { Page } from './sales-api';

// The permissions of SalesModule in the backend.
export const READ_ORDERS = 'sales.order.read';
export const MANAGE_ORDERS = 'sales.order.manage';
export const DISPATCH_GOODS = 'sales.dispatch.manage';
export const RETURN_GOODS = 'sales.return.manage';

/** Where the pages live, as registered in the manifest. */
export const ORDERS_URL = '/apps/sales/orders';
export const DISPATCHES_URL = '/apps/sales/dispatches';
export const RETURNS_URL = '/apps/sales/returns';
/** Pages of other modules that these pages link to. */
export const PRODUCT_URL = '/apps/inventory/products';
export const STOCK_DOCUMENT_URL = '/apps/inventory/stock-documents';

/** A record of another module. Code and name are null when it can no longer be read. */
export interface Reference {
  readonly id: string;
  readonly code: string | null;
  readonly name: string | null;
  readonly active?: boolean;
}

export type OrderStatus =
  'DRAFT' | 'CONFIRMED' | 'PARTLY_DISPATCHED' | 'DISPATCHED' | 'CLOSED' | 'CANCELLED';
/** Dispatches and returns share these. */
export type MovementStatus = 'DRAFT' | 'POSTED' | 'CANCELLED';

export const ORDER_STATUSES: readonly OrderStatus[] = [
  'DRAFT',
  'CONFIRMED',
  'PARTLY_DISPATCHED',
  'DISPATCHED',
  'CLOSED',
  'CANCELLED',
];
export const MOVEMENT_STATUSES: readonly MovementStatus[] = ['DRAFT', 'POSTED', 'CANCELLED'];

export interface DeliveryAddress {
  readonly label: string;
  readonly line1: string;
  readonly line2: string | null;
  readonly city: string;
  readonly region: string | null;
  readonly postalCode: string | null;
  readonly country: string;
}

export interface OrderListItem {
  readonly id: string;
  readonly number: string;
  readonly status: OrderStatus;
  readonly customer: Reference;
  readonly warehouse: Reference;
  readonly requestedOn: string | null;
  readonly customerReference: string | null;
  readonly lineCount: number;
  readonly fullyReserved: boolean;
  readonly createdAt: string;
}

/** Quantity is in unit; the others are in baseUnit, and only filled in once confirmed. */
export interface OrderLine {
  readonly lineNumber: number;
  readonly product: Reference;
  readonly unit: Reference;
  readonly quantity: number;
  readonly baseUnit: Reference | null;
  readonly baseQuantity: number | null;
  readonly reserved: number;
  readonly dispatched: number;
  readonly returned: number;
  readonly shortfall: number;
  readonly note: string | null;
}

export interface MovementSummary {
  readonly id: string;
  readonly number: string;
  readonly status: MovementStatus;
  readonly postingDate: string | null;
}

export interface Order {
  readonly id: string;
  readonly number: string;
  readonly status: OrderStatus;
  readonly customer: Reference;
  readonly warehouse: Reference;
  readonly requestedOn: string | null;
  readonly customerReference: string | null;
  readonly note: string | null;
  readonly address: DeliveryAddress | null;
  readonly fullyReserved: boolean;
  readonly lines: readonly OrderLine[];
  readonly createdAt: string;
  readonly updatedAt: string;
  readonly createdBy: string;
  readonly confirmedAt: string | null;
  readonly confirmedBy: string | null;
  readonly cancelledAt: string | null;
  readonly cancelledBy: string | null;
  readonly closedAt: string | null;
  readonly closedBy: string | null;
  readonly dispatches: readonly MovementSummary[];
  readonly returns: readonly MovementSummary[];
}

export interface OrderChanges {
  readonly customerId: string;
  readonly warehouseId: string;
  /** Null for the customer's default address. */
  readonly deliveryAddressId: string | null;
  readonly requestedOn: string | null;
  readonly customerReference: string;
  readonly note: string;
  readonly lines: readonly {
    readonly productId: string;
    readonly unitId: string;
    readonly quantity: string;
    readonly note: string;
  }[];
}

export type MovementKind = 'dispatch' | 'return';

/** All quantities in baseUnit. */
export interface MovementLine {
  readonly lineNumber: number;
  readonly orderLine: number;
  readonly product: Reference;
  readonly baseUnit: Reference | null;
  readonly quantity: number;
  /** Dispatches only: the order line's figures as they are now. */
  readonly ordered?: number | null;
  readonly reserved?: number;
  readonly dispatched: number;
  /** Returns only. */
  readonly returned?: number;
}

/** A dispatch or a customer return. */
export interface Movement {
  readonly id: string;
  readonly number: string;
  readonly status: MovementStatus;
  readonly order: { readonly id: string; readonly number: string; readonly status: OrderStatus };
  readonly customer: Reference;
  readonly warehouse: Reference;
  /** Dispatches only: the order's delivery address. */
  readonly address?: DeliveryAddress | null;
  readonly carrierReference?: string | null;
  /** Returns only. */
  readonly reason?: string;
  readonly customerReference?: string | null;
  readonly note: string | null;
  readonly lines: readonly MovementLine[];
  readonly createdAt: string;
  readonly updatedAt: string;
  readonly createdBy: string;
  readonly postedAt: string | null;
  readonly postedBy: string | null;
  readonly postingDate: string | null;
  readonly stockDocumentId: string | null;
}

export interface MovementListItem {
  readonly id: string;
  readonly number: string;
  readonly status: MovementStatus;
  readonly order: { readonly id: string; readonly number: string; readonly status: OrderStatus };
  readonly customer: Reference;
  readonly warehouse: Reference;
  readonly carrierReference?: string | null;
  readonly reason?: string;
  readonly customerReference?: string | null;
  readonly lineCount: number;
  readonly createdAt: string;
  readonly postingDate: string | null;
}

export interface MovementChanges {
  /** Dispatches. */
  readonly carrierReference?: string;
  /** Returns. */
  readonly reason?: string;
  readonly customerReference?: string;
  readonly note: string;
  readonly lines: readonly { readonly orderLine: number; readonly quantity: string }[];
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

export interface Availability {
  readonly productId: string;
  readonly baseUnit: Reference | null;
  readonly onHand: number;
  readonly reserved: number;
  readonly available: number;
}

export const ORDER_SORTS = ['number', 'status', 'requestedOn', 'createdAt'] as const;
export type OrderSort = (typeof ORDER_SORTS)[number];
export const MOVEMENT_SORTS = ['number', 'status', 'postingDate', 'createdAt'] as const;
export type MovementSort = (typeof MOVEMENT_SORTS)[number];

export interface ListQuery<S extends string> {
  readonly page: number;
  readonly size: number;
  readonly search: string;
  readonly sort: S;
  readonly direction: Direction;
}

export interface OrderQuery extends ListQuery<OrderSort> {
  readonly status?: OrderStatus;
  readonly customer: string;
}

export interface MovementQuery extends ListQuery<MovementSort> {
  readonly status?: MovementStatus;
  readonly order: string;
}

export type OrderAction = 'confirm' | 'reserve' | 'cancel' | 'close';

const OPTIONS = { page: 0, size: 100, sort: 'code', direction: 'asc', active: true } as const;

const PATHS: Record<MovementKind, string> = { dispatch: 'dispatches', return: 'returns' };

/** Sales orders, dispatches and customer returns of the logged-in user's organization. */
@Injectable({ providedIn: 'root' })
export class SalesOrderApi {
  private readonly http = inject(HttpClient);
  private readonly base = inject(APP_CONFIG).apiBaseUrl;
  private readonly url = `${this.base}/api/v1/sales`;

  orders({ status, customer, search, ...query }: OrderQuery): Promise<Page<OrderListItem>> {
    const params = {
      ...query,
      ...(search ? { search } : {}),
      ...(status ? { status } : {}),
      ...(customer ? { customerId: customer } : {}),
    };
    return firstValueFrom(this.http.get<Page<OrderListItem>>(`${this.url}/orders`, { params }));
  }

  order(id: string): Promise<Order> {
    return firstValueFrom(this.http.get<Order>(this.orderAt(id)));
  }

  createOrder(changes: OrderChanges): Promise<Order> {
    return firstValueFrom(this.http.post<Order>(`${this.url}/orders`, changes));
  }

  updateOrder(id: string, changes: OrderChanges): Promise<Order> {
    return firstValueFrom(this.http.put<Order>(this.orderAt(id), changes));
  }

  /** For confirm, `partial` reserves what is available when a line is short. */
  changeOrder(id: string, action: OrderAction, partial = false): Promise<Order> {
    const body = action === 'confirm' && partial ? { partial: true } : null;
    return firstValueFrom(this.http.post<Order>(`${this.orderAt(id)}/${action}`, body));
  }

  movements(kind: MovementKind, { status, order, search, ...query }: MovementQuery) {
    const params = {
      ...query,
      ...(search ? { search } : {}),
      ...(status ? { status } : {}),
      ...(order ? { salesOrderId: order } : {}),
    };
    return firstValueFrom(
      this.http.get<Page<MovementListItem>>(`${this.url}/${PATHS[kind]}`, { params }),
    );
  }

  movement(kind: MovementKind, id: string): Promise<Movement> {
    return firstValueFrom(this.http.get<Movement>(this.movementAt(kind, id)));
  }

  createMovement(kind: MovementKind, orderId: string, changes: MovementChanges): Promise<Movement> {
    return firstValueFrom(
      this.http.post<Movement>(`${this.orderAt(orderId)}/${PATHS[kind]}`, changes),
    );
  }

  updateMovement(kind: MovementKind, id: string, changes: MovementChanges): Promise<Movement> {
    return firstValueFrom(this.http.put<Movement>(this.movementAt(kind, id), changes));
  }

  changeMovement(kind: MovementKind, id: string, action: 'post' | 'cancel'): Promise<Movement> {
    return firstValueFrom(this.http.post<Movement>(`${this.movementAt(kind, id)}/${action}`, null));
  }

  availability(warehouseId: string, productIds: readonly string[]): Promise<Availability[]> {
    const params = { warehouseId, productId: [...productIds] };
    return firstValueFrom(this.http.get<Availability[]>(`${this.url}/availability`, { params }));
  }

  /** Active customers by code. */
  async customerOptions(): Promise<readonly Reference[]> {
    const page = await firstValueFrom(
      this.http.get<Page<Reference>>(`${this.url}/customers`, { params: OPTIONS }),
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
    return firstValueFrom(
      this.http.get<ProductUnits>(
        `${this.base}/api/v1/inventory/products/${encodeURIComponent(productId)}`,
      ),
    );
  }

  private orderAt(id: string): string {
    return `${this.url}/orders/${encodeURIComponent(id)}`;
  }

  private movementAt(kind: MovementKind, id: string): string {
    return `${this.url}/${PATHS[kind]}/${encodeURIComponent(id)}`;
  }
}
