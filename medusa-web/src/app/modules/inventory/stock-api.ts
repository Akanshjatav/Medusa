import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { APP_CONFIG } from '../../core/config/app-config';
import { Direction } from '../../core/ui/list-query';
import { Page, UnitReference, WarehouseReference } from './inventory-api';

export const RECEIVE_STOCK = 'inventory.stock.receive';
export const ISSUE_STOCK = 'inventory.stock.issue';
export const ADJUST_STOCK = 'inventory.stock.adjust';
export const REVERSE_STOCK = 'inventory.stock.reverse';
export const REPAIR_STOCK = 'inventory.stock.repair';

/** Where the pages live, as registered in the manifest. */
export const STOCK_URL = '/apps/inventory/stock';
export const STOCK_DOCUMENTS_URL = '/apps/inventory/stock-documents';
export const MOVEMENTS_URL = '/apps/inventory/movements';

export interface ProductReference {
  readonly id: string;
  readonly code: string;
  readonly name: string;
  readonly active: boolean;
}

export interface StockLevel {
  readonly product: ProductReference;
  readonly warehouse: WarehouseReference;
  readonly onHand: number;
  /** Set aside for orders; it cannot be issued by hand. */
  readonly reserved: number;
  /** Held while it waits for inspection; it cannot be used. */
  readonly inspection: number;
  /** Held as blocked, such as under a recall; it cannot be used. */
  readonly blocked: number;
  /** On hand minus reserved, inspection and blocked. */
  readonly available: number;
  /** The product's base unit. */
  readonly unit: UnitReference;
  readonly updatedAt: string;
}

/** A stock total that is not the sum of its movements. */
export interface StockDiscrepancy {
  readonly product: ProductReference;
  readonly warehouse: WarehouseReference;
  readonly locationId: string | null;
  /** The sum of the movements, which is the truth. */
  readonly expected: number;
  /** The total that the stock page shows. */
  readonly recorded: number;
  /** Recorded minus expected. */
  readonly difference: number;
  readonly unit: UnitReference;
}

export interface StockCheckReport {
  readonly checkedAt: string;
  readonly checkedStocks: number;
  readonly totalDiscrepancies: number;
  /** Totals whose reserved quantity is not the sum of their reservations; should be 0. */
  readonly reservationDiscrepancies: number;
  /** Totals whose inspection or blocked quantity is not the sum of their holds; should be 0. */
  readonly holdDiscrepancies: number;
  /** The largest differences; not always all of them. */
  readonly discrepancies: readonly StockDiscrepancy[];
}

export const DOCUMENT_TYPES = ['RECEIPT', 'ISSUE', 'ADJUSTMENT', 'REVERSAL'] as const;
export type DocumentType = (typeof DOCUMENT_TYPES)[number];
export const TYPE_LABELS: Record<DocumentType, string> = {
  RECEIPT: 'Receipt',
  ISSUE: 'Issue',
  ADJUSTMENT: 'Adjustment',
  REVERSAL: 'Reversal',
};

export const DOCUMENT_STATUSES = ['DRAFT', 'POSTED', 'CANCELLED'] as const;
export type DocumentStatus = (typeof DOCUMENT_STATUSES)[number];

export interface StockMovement {
  readonly id: string;
  readonly documentId: string;
  readonly documentType: DocumentType;
  readonly product: ProductReference;
  readonly warehouse: WarehouseReference;
  /** In the base unit; below zero when stock left. */
  readonly quantity: number;
  readonly unit: UnitReference;
  /** A date without a time, in the organization's time zone. */
  readonly postingDate: string;
}

export interface StockDocumentListItem {
  readonly id: string;
  readonly type: DocumentType;
  readonly status: DocumentStatus;
  /** Whether reversals have undone it completely. Its status stays POSTED. */
  readonly reversed: boolean;
  /** Whether they have undone only a part of it. */
  readonly partlyReversed: boolean;
  readonly warehouse: WarehouseReference;
  readonly reference: string | null;
  readonly postingDate: string | null;
  readonly createdAt: string;
}

export type StockDirection = 'IN' | 'OUT';

export interface StockDocumentLine {
  readonly lineNumber: number;
  readonly product: ProductReference;
  readonly direction: StockDirection;
  /** As entered, in `unit`. */
  readonly quantity: number;
  readonly unit: UnitReference;
  readonly baseQuantity: number;
  readonly baseUnit: UnitReference;
  /** How much of `baseQuantity` reversals have undone. */
  readonly reversedQuantity: number;
}

export interface StockDocument {
  readonly id: string;
  readonly type: DocumentType;
  readonly status: DocumentStatus;
  /** On a reversal, the document it undoes. */
  readonly reversesId: string | null;
  /** The reversals of this document, oldest first. */
  readonly reversedByIds: readonly string[];
  /** Whether they have undone it completely. */
  readonly reversed: boolean;
  /** Made by another module, such as a dispatch of Sales; corrected there, never reversed here. */
  readonly madeByModule: boolean;
  readonly warehouse: WarehouseReference;
  readonly reference: string | null;
  readonly note: string | null;
  readonly postingDate: string | null;
  readonly postedAt: string | null;
  readonly postedBy: string | null;
  readonly cancelledAt: string | null;
  readonly cancelledBy: string | null;
  readonly createdAt: string;
  readonly createdBy: string;
  readonly lines: readonly StockDocumentLine[];
}

/** Such as "Receipt · DN-1042". */
export function documentTitle(document: StockDocument): string {
  const label = TYPE_LABELS[document.type];
  return document.reference ? `${label} · ${document.reference}` : label;
}

/** Whether anything on the document can still be reversed. */
export function canBeReversed(document: StockDocument): boolean {
  return (
    document.status === 'POSTED' &&
    document.type !== 'REVERSAL' &&
    !document.reversed &&
    !document.madeByModule
  );
}

/** In the base unit, rounded to the 4 decimals that the backend stores. */
export function leftToReverse(line: StockDocumentLine): number {
  return Math.round((line.baseQuantity - line.reversedQuantity) * 10_000) / 10_000;
}

/** Which permission a draft of each type needs to be posted or cancelled. */
export const TYPE_PERMISSIONS: Record<DocumentType, string> = {
  RECEIPT: RECEIVE_STOCK,
  ISSUE: ISSUE_STOCK,
  ADJUSTMENT: ADJUST_STOCK,
  REVERSAL: REVERSE_STOCK,
};

export const STOCK_SORTS = ['product', 'onHand', 'updatedAt'] as const;
export const DOCUMENT_SORTS = ['type', 'status', 'postingDate', 'createdAt'] as const;

/** Empty filters are left out of the request. */
export interface StockQuery {
  readonly page: number;
  readonly size: number;
  readonly direction: Direction;
  readonly [filter: string]: string | number;
}

export interface NewStockDocument {
  readonly warehouseId: string;
  readonly reference: string;
  readonly note: string;
  /** True to save it without moving stock. */
  readonly draft: boolean;
  readonly lines: readonly {
    readonly productId: string;
    readonly unitId: string;
    readonly quantity: string;
    /** Only for adjustments. */
    readonly direction?: StockDirection;
  }[];
}

export type StockCommand = 'receive' | 'issue' | 'adjust';

const COMMAND_PATHS: Record<StockCommand, string> = {
  receive: 'receipts',
  issue: 'issues',
  adjust: 'adjustments',
};

/**
 * Identifies one user action. The backend moves stock once per key, so sending an action again
 * with the same key is safe. Not crypto.randomUUID, which plain http addresses do not have.
 */
export function newActionKey(): string {
  return Array.from(crypto.getRandomValues(new Uint8Array(16)), (byte) =>
    byte.toString(16).padStart(2, '0'),
  ).join('');
}

/** The stock of the logged-in user's organization. */
@Injectable({ providedIn: 'root' })
export class StockApi {
  private readonly http = inject(HttpClient);
  private readonly url = `${inject(APP_CONFIG).apiBaseUrl}/api/v1/inventory`;

  levels(query: StockQuery): Promise<Page<StockLevel>> {
    return this.list('balances', query);
  }

  movements(query: StockQuery): Promise<Page<StockMovement>> {
    return this.list('movements', query);
  }

  documents(query: StockQuery): Promise<Page<StockDocumentListItem>> {
    return this.list('stock-documents', query);
  }

  document(id: string): Promise<StockDocument> {
    return firstValueFrom(this.http.get<StockDocument>(this.at(id)));
  }

  create(command: StockCommand, key: string, document: NewStockDocument): Promise<StockDocument> {
    return this.send(`${this.url}/${COMMAND_PATHS[command]}`, key, document);
  }

  /** Posts or cancels a draft. */
  change(id: string, key: string, operation: 'post' | 'cancel'): Promise<StockDocument> {
    return this.send(`${this.at(id)}/${operation}`, key, null);
  }

  /** Returns the new document that undoes the given lines. Quantities are in the base unit. */
  reverse(
    id: string,
    key: string,
    note: string,
    lines: readonly { readonly lineNumber: number; readonly quantity: string }[],
  ): Promise<StockDocument> {
    return this.send(`${this.at(id)}/reverse`, key, { note, lines });
  }

  /** Compares all stock totals with their movements. Changes nothing. */
  check(): Promise<StockCheckReport> {
    return firstValueFrom(this.http.get<StockCheckReport>(`${this.url}/reconciliation`));
  }

  /** Refused when either number has changed since the check, so sending it twice is safe. */
  async repair(found: StockDiscrepancy, reason: string): Promise<void> {
    await firstValueFrom(
      this.http.post(`${this.url}/reconciliation/repairs`, {
        productId: found.product.id,
        warehouseId: found.warehouse.id,
        locationId: found.locationId,
        expected: found.expected,
        recorded: found.recorded,
        reason,
      }),
    );
  }

  private send(url: string, key: string, body: unknown): Promise<StockDocument> {
    return firstValueFrom(
      this.http.post<StockDocument>(url, body, { headers: { 'Idempotency-Key': key } }),
    );
  }

  private list<T>(resource: string, query: StockQuery): Promise<Page<T>> {
    const params = Object.fromEntries(Object.entries(query).filter(([, value]) => value !== ''));
    return firstValueFrom(this.http.get<Page<T>>(`${this.url}/${resource}`, { params }));
  }

  private at(id: string): string {
    return `${this.url}/stock-documents/${encodeURIComponent(id)}`;
  }
}
