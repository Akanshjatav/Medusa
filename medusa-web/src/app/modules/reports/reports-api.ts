import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { APP_CONFIG } from '../../core/config/app-config';

/** The permissions of ReportsModule in the backend. */
export const STOCK_REPORTS = 'reports.stock.read';
export const PURCHASE_REPORTS = 'reports.purchase.read';
export const SALES_REPORTS = 'reports.sales.read';

export interface Money {
  readonly currency: string;
  /** For stock: the average price paid per base unit. */
  readonly unitPrice: number | null;
  readonly value: number;
}

export interface StockRow {
  readonly productId: string;
  readonly productCode: string;
  readonly productName: string;
  readonly unitCode: string;
  readonly warehouseId: string;
  readonly warehouseCode: string | null;
  readonly warehouseName: string | null;
  readonly onHand: number;
  readonly reserved: number;
  readonly inspection: number;
  readonly blocked: number;
  readonly available: number;
  readonly values: readonly Money[];
}

/** Rows are the first 500; totals cover all of them. */
export interface StockReport {
  readonly rows: readonly StockRow[];
  readonly totalRows: number;
  readonly valued: boolean;
  readonly totals: readonly Money[];
  readonly unpriced: number;
}

export interface MovementRow {
  readonly postingDate: string;
  readonly postedAt: string;
  readonly documentId: string;
  readonly kind: string;
  readonly madeByModule: boolean;
  readonly reference: string | null;
  readonly productId: string;
  readonly productCode: string;
  readonly productName: string;
  readonly unitCode: string;
  readonly warehouseId: string;
  readonly warehouseCode: string | null;
  readonly warehouseName: string | null;
  readonly quantity: number;
  readonly balanceAfter: number;
}

export interface MovementReport {
  readonly rows: readonly MovementRow[];
  readonly totalRows: number;
  /** Only when one product is chosen. */
  readonly totalIn: number | null;
  readonly totalOut: number | null;
}

export interface SpendRow {
  readonly supplierId: string;
  readonly supplierCode: string | null;
  readonly supplierName: string | null;
  readonly currency: string;
  readonly receipts: number;
  readonly value: number;
  readonly unpricedLines: number;
}

export interface SpendReport {
  readonly rows: readonly SpendRow[];
  readonly totalRows: number;
  readonly totals: readonly Money[];
}

export interface SalesRow {
  readonly customerId: string | null;
  readonly customerCode: string | null;
  readonly customerName: string | null;
  readonly productId: string;
  readonly productCode: string | null;
  readonly productName: string | null;
  readonly unitCode: string | null;
  readonly ordered: number;
  readonly dispatched: number;
  readonly returned: number;
}

export interface SalesReport {
  readonly by: 'CUSTOMER' | 'PRODUCT';
  readonly rows: readonly SalesRow[];
  readonly totalRows: number;
}

/** A record to filter by. */
export interface Option {
  readonly id: string;
  readonly code: string;
  readonly name: string;
}

/** Filters; empty values are left out. */
export type ReportQuery = Readonly<Record<string, string | undefined>>;

export interface CsvFile {
  readonly name: string;
  readonly content: string;
}

const OPTIONS = { page: 0, size: 100, sort: 'code', direction: 'asc', active: true } as const;

@Injectable({ providedIn: 'root' })
export class ReportsApi {
  private readonly http = inject(HttpClient);
  private readonly base = inject(APP_CONFIG).apiBaseUrl;
  private readonly url = `${this.base}/api/v1/reports`;

  stock(query: ReportQuery): Promise<StockReport> {
    return this.get('stock', query);
  }

  movements(query: ReportQuery): Promise<MovementReport> {
    return this.get('movements', query);
  }

  purchases(query: ReportQuery): Promise<SpendReport> {
    return this.get('purchases', query);
  }

  sales(query: ReportQuery): Promise<SalesReport> {
    return this.get('sales', query);
  }

  /** Every row of a report as CSV, named as the server names it. */
  async csv(report: string, query: ReportQuery): Promise<CsvFile> {
    const response = await firstValueFrom(
      this.http.get(`${this.url}/${report}.csv`, {
        params: params(query),
        observe: 'response',
        responseType: 'text',
      }),
    );
    const disposition = response.headers.get('Content-Disposition') ?? '';
    const name = /filename="?([^";]+)"?/.exec(disposition)?.[1] ?? `${report}.csv`;
    return { name, content: response.body ?? '' };
  }

  /** The first 100 by code; empty without the permission to read them. */
  options(kind: 'warehouses' | 'products' | 'suppliers' | 'customers'): Promise<readonly Option[]> {
    const path = {
      warehouses: 'warehouse/warehouses',
      products: 'inventory/products',
      suppliers: 'supplier/suppliers',
      customers: 'sales/customers',
    }[kind];
    return firstValueFrom(
      this.http.get<{ items: Option[] }>(`${this.base}/api/v1/${path}`, { params: OPTIONS }),
    ).then(
      (page) => page.items,
      () => [],
    );
  }

  private get<T>(report: string, query: ReportQuery): Promise<T> {
    return firstValueFrom(this.http.get<T>(`${this.url}/${report}`, { params: params(query) }));
  }
}

function params(query: ReportQuery): HttpParams {
  let result = new HttpParams();
  for (const [key, value] of Object.entries(query)) {
    if (value) {
      result = result.set(key, value);
    }
  }
  return result;
}

/** Saves text as a file in the browser's downloads. */
export function save(file: CsvFile): void {
  const link = document.createElement('a');
  // The mark at the start tells spreadsheets the file is UTF-8; reading the answer as text drops it.
  const content = file.content.startsWith('\uFEFF') ? file.content : '\uFEFF' + file.content;
  link.href = URL.createObjectURL(new Blob([content], { type: 'text/csv;charset=utf-8' }));
  link.download = file.name;
  link.click();
  URL.revokeObjectURL(link.href);
}

/** The first day of this month and today, as yyyy-mm-dd in the browser's time zone. */
export function thisMonth(today = new Date()): { from: string; to: string } {
  const day = (date: Date) =>
    `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
  return { from: day(new Date(today.getFullYear(), today.getMonth(), 1)), to: day(today) };
}

export function money(values: readonly Money[]): string {
  return values
    .map(
      (value) =>
        `${value.currency} ${value.value.toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`,
    )
    .join(', ');
}
