import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { APP_CONFIG } from '../../core/config/app-config';
import { Direction } from '../../core/ui/list-query';

// The permissions of QualityModule in the backend.
export const READ_QUALITY = 'quality.inspection.read';
export const DECIDE_INSPECTIONS = 'quality.inspection.decide';
export const MANAGE_RULES = 'quality.rule.manage';
export const MANAGE_RECALLS = 'quality.recall.manage';

/** Where the pages live, as registered in the manifest. */
export const INSPECTIONS_URL = '/apps/quality/inspections';
export const RULES_URL = '/apps/quality/rules';
export const RECALLS_URL = '/apps/quality/recalls';
/** Pages of other modules that these pages link to. */
export const PRODUCT_URL = '/apps/inventory/products';
export const STOCK_DOCUMENT_URL = '/apps/inventory/stock-documents';
export const RETURN_URL = '/apps/sales/returns';
export const RECEIPT_URL = '/apps/procurement/receipts';
export const ORDER_URL = '/apps/sales/orders';
export const CUSTOMER_URL = '/apps/sales/customers';

/** The source values of Inspection in the backend. */
export const FROM_RETURN = 'sales.return';
export const FROM_RECEIPT = 'procurement.goods-receipt';

export interface Page<T> {
  readonly items: readonly T[];
  readonly page: number;
  readonly size: number;
  readonly totalItems: number;
}

/** A record of another module. Code and name are null when it can no longer be read. */
export interface Reference {
  readonly id: string;
  readonly code: string | null;
  readonly name: string | null;
  readonly active?: boolean;
}

export type InspectionStatus = 'OPEN' | 'BLOCKED' | 'DONE';
export type RecallStatus = 'OPEN' | 'CLOSED';
export type Stage = 'WAITING' | 'BLOCKED';
export type DecisionAction = 'RELEASE' | 'BLOCK' | 'SCRAP';
export type Resolution = 'RELEASE' | 'SCRAP';

export const INSPECTION_STATUSES: readonly InspectionStatus[] = ['OPEN', 'BLOCKED', 'DONE'];
export const RECALL_STATUSES: readonly RecallStatus[] = ['OPEN', 'CLOSED'];
export const INSPECTION_SORTS = ['number', 'status', 'createdAt', 'updatedAt'] as const;
export type InspectionSort = (typeof INSPECTION_SORTS)[number];

export interface InspectionListItem {
  readonly id: string;
  readonly number: string;
  readonly status: InspectionStatus;
  readonly source: string;
  readonly sourceReference: string | null;
  readonly warehouse: Reference;
  readonly lineCount: number;
  readonly waiting: number;
  readonly blocked: number;
  readonly createdAt: string;
  readonly updatedAt: string;
}

export interface InspectionLine {
  readonly id: string;
  readonly lineNumber: number;
  readonly product: Reference;
  readonly unit: Reference;
  readonly quantity: number;
  readonly waiting: number;
  readonly blocked: number;
  readonly released: number;
  readonly scrapped: number;
}

export interface Decision {
  readonly id: string;
  readonly lineId: string;
  readonly from: Stage;
  readonly action: DecisionAction;
  readonly quantity: number;
  readonly note: string | null;
  readonly stockDocumentId: string | null;
  readonly decidedAt: string;
  readonly decidedBy: string;
}

export interface Inspection {
  readonly id: string;
  readonly number: string;
  readonly status: InspectionStatus;
  readonly source: string;
  readonly sourceId: string;
  readonly sourceReference: string | null;
  readonly sourceNote: string | null;
  readonly warehouse: Reference;
  readonly createdAt: string;
  readonly createdBy: string;
  readonly updatedAt: string;
  readonly finishedAt: string | null;
  readonly version: number;
  readonly lines: readonly InspectionLine[];
  readonly decisions: readonly Decision[];
}

export interface DecisionLine {
  readonly lineId: string;
  readonly from: Stage;
  readonly action: DecisionAction;
  readonly quantity: number;
}

export interface InspectionQuery {
  readonly page: number;
  readonly size: number;
  readonly search: string;
  readonly status?: InspectionStatus;
  readonly sort: InspectionSort;
  readonly direction: Direction;
}

export interface ProductRule {
  readonly product: Reference;
  readonly inspectOnReceipt: boolean;
  readonly note: string | null;
  readonly updatedAt: string | null;
  readonly updatedBy: string | null;
}

export interface RecallListItem {
  readonly id: string;
  readonly number: string;
  readonly status: RecallStatus;
  readonly product: Reference;
  readonly dispatchedFrom: string;
  readonly dispatchedTo: string;
  readonly reason: string;
  readonly blocked: number;
  readonly createdAt: string;
}

export interface RecallStock {
  readonly warehouse: Reference;
  readonly blocked: number;
  readonly released: number;
  readonly scrapped: number;
  readonly stockDocumentId: string | null;
}

export interface AffectedDispatch {
  readonly dispatchId: string;
  readonly dispatchNumber: string;
  readonly postingDate: string;
  readonly salesOrderId: string;
  readonly salesOrderNumber: string;
  readonly customerId: string;
  readonly customerCode: string;
  readonly customerName: string;
  readonly quantity: number;
}

export interface Recall {
  readonly id: string;
  readonly number: string;
  readonly status: RecallStatus;
  readonly product: Reference;
  readonly unit: Reference | null;
  readonly dispatchedFrom: string;
  readonly dispatchedTo: string;
  readonly reason: string;
  readonly createdAt: string;
  readonly createdBy: string;
  readonly closedAt: string | null;
  readonly closedBy: string | null;
  readonly resolution: Resolution | null;
  readonly closingNote: string | null;
  readonly version: number;
  readonly stock: readonly RecallStock[];
  /** Whether Sales is active; dispatches are only known then. */
  readonly salesActive: boolean;
  readonly dispatches: readonly AffectedDispatch[];
}

export interface RecallChanges {
  readonly productId: string;
  readonly dispatchedFrom: string;
  readonly dispatchedTo: string;
  readonly reason: string;
  readonly warehouseIds: readonly string[];
}

export interface ProductChoice {
  readonly id: string;
  readonly code: string;
  readonly name: string;
}

/**
 * Identifies one save of decisions. The backend applies a key once, so sending again with the same
 * key is safe. Not crypto.randomUUID, which plain http addresses do not have.
 */
export function newActionKey(): string {
  return Array.from(crypto.getRandomValues(new Uint8Array(16)), (byte) =>
    byte.toString(16).padStart(2, '0'),
  ).join('');
}

const OPTIONS = { page: 0, size: 100, sort: 'code', direction: 'asc', active: true } as const;

/** Inspections, inspection rules and recalls of the logged-in user's organization. */
@Injectable({ providedIn: 'root' })
export class QualityApi {
  private readonly http = inject(HttpClient);
  private readonly base = inject(APP_CONFIG).apiBaseUrl;
  private readonly url = `${this.base}/api/v1/quality`;

  inspections({ status, search, ...query }: InspectionQuery): Promise<Page<InspectionListItem>> {
    const params = { ...query, ...(search ? { search } : {}), ...(status ? { status } : {}) };
    return firstValueFrom(
      this.http.get<Page<InspectionListItem>>(`${this.url}/inspections`, { params }),
    );
  }

  inspection(id: string): Promise<Inspection> {
    return firstValueFrom(this.http.get<Inspection>(this.at('inspections', id)));
  }

  /**
   * Records decisions. The backend applies one key once, so sending the same decisions again with
   * the same key, after a lost answer, is safe.
   */
  decide(
    id: string,
    key: string,
    lines: readonly DecisionLine[],
    note: string,
  ): Promise<Inspection> {
    return firstValueFrom(
      this.http.post<Inspection>(
        `${this.at('inspections', id)}/decisions`,
        { lines, note: note || null },
        { headers: { 'Idempotency-Key': key } },
      ),
    );
  }

  /** The products inspected on receipt, last changed first. */
  rules(page: number, size: number): Promise<Page<ProductRule>> {
    return firstValueFrom(
      this.http.get<Page<ProductRule>>(`${this.url}/product-rules`, { params: { page, size } }),
    );
  }

  setRule(productId: string, inspectOnReceipt: boolean, note: string | null): Promise<ProductRule> {
    return firstValueFrom(
      this.http.put<ProductRule>(this.at('product-rules', productId), { inspectOnReceipt, note }),
    );
  }

  recalls(page: number, size: number, status?: RecallStatus): Promise<Page<RecallListItem>> {
    const params = { page, size, ...(status ? { status } : {}) };
    return firstValueFrom(this.http.get<Page<RecallListItem>>(`${this.url}/recalls`, { params }));
  }

  recall(id: string): Promise<Recall> {
    return firstValueFrom(this.http.get<Recall>(this.at('recalls', id)));
  }

  openRecall(changes: RecallChanges): Promise<Recall> {
    return firstValueFrom(this.http.post<Recall>(`${this.url}/recalls`, changes));
  }

  /** Closing a closed recall returns it unchanged, so this is safe to repeat. */
  closeRecall(id: string, resolution: Resolution, note: string): Promise<Recall> {
    return firstValueFrom(
      this.http.post<Recall>(`${this.at('recalls', id)}/close`, {
        resolution,
        note: note || null,
      }),
    );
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

  private at(path: string, id: string): string {
    return `${this.url}/${path}/${encodeURIComponent(id)}`;
  }
}
