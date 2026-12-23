import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { APP_CONFIG } from '../../core/config/app-config';

// The permissions of PlanningModule in the backend, and Procurement's to make requisitions.
export const READ_PLANNING = 'planning.read';
export const MANAGE_PLANNING = 'planning.manage';
export const REQUEST_PURCHASES = 'procurement.requisition.manage';

/** Where the pages live, as registered in the manifest. */
export const SUGGESTIONS_URL = '/apps/planning/suggestions';
export const PLANS_URL = '/apps/planning/plans';
/** Pages of other modules that these pages link to. */
export const PRODUCT_URL = '/apps/inventory/products';
export const REQUISITION_URL = '/apps/procurement/requisitions';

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

/** Quantities are in the product's base unit. */
export interface StockPlan {
  readonly warehouse: Reference;
  readonly product: Reference;
  readonly unit: Reference | null;
  readonly minimum: number;
  readonly reorderPoint: number;
  readonly maximum: number;
  readonly leadTimeDays: number;
  readonly updatedAt: string;
  readonly updatedBy: string;
  readonly version: number;
}

export interface PlanChanges {
  readonly minimum: number;
  readonly reorderPoint: number;
  readonly maximum: number;
  readonly leadTimeDays: number;
}

export interface Suggestion {
  readonly product: Reference;
  readonly unit: Reference;
  readonly minimum: number;
  readonly reorderPoint: number;
  readonly maximum: number;
  readonly available: number;
  readonly onOrder: number;
  readonly requested: number;
  readonly projected: number;
  readonly belowMinimum: boolean;
  readonly quantity: number;
  readonly neededBy: string;
}

export interface Suggestions {
  readonly warehouse: Reference;
  readonly today: string;
  readonly plans: number;
  readonly items: readonly Suggestion[];
}

export interface Reordered {
  readonly requisitionId: string;
  readonly requisitionNumber: string;
  readonly lines: readonly Suggestion[];
}

export interface ProductChoice {
  readonly id: string;
  readonly code: string;
  readonly name: string;
}

const OPTIONS = { page: 0, size: 100, sort: 'code', direction: 'asc', active: true } as const;

/** Stock plans and reorder suggestions of the logged-in user's organization. */
@Injectable({ providedIn: 'root' })
export class PlanningApi {
  private readonly http = inject(HttpClient);
  private readonly base = inject(APP_CONFIG).apiBaseUrl;
  private readonly url = `${this.base}/api/v1/planning`;

  plans(page: number, size: number, warehouseId: string): Promise<Page<StockPlan>> {
    const params = { page, size, ...(warehouseId ? { warehouseId } : {}) };
    return firstValueFrom(this.http.get<Page<StockPlan>>(`${this.url}/stock-plans`, { params }));
  }

  /** Creates or replaces the plan of a product in a warehouse. */
  setPlan(warehouseId: string, productId: string, changes: PlanChanges): Promise<StockPlan> {
    return firstValueFrom(this.http.put<StockPlan>(this.plan(warehouseId, productId), changes));
  }

  async removePlan(warehouseId: string, productId: string): Promise<void> {
    await firstValueFrom(this.http.delete(this.plan(warehouseId, productId)));
  }

  suggestions(warehouseId: string): Promise<Suggestions> {
    return firstValueFrom(
      this.http.get<Suggestions>(`${this.url}/suggestions`, { params: { warehouseId } }),
    );
  }

  /** One draft requisition of the chosen suggestions. */
  reorder(warehouseId: string, productIds: readonly string[], note: string): Promise<Reordered> {
    return firstValueFrom(
      this.http.post<Reordered>(`${this.url}/suggestions/requisition`, {
        warehouseId,
        productIds,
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

  private plan(warehouseId: string, productId: string): string {
    return `${this.url}/stock-plans/${encodeURIComponent(warehouseId)}/${encodeURIComponent(productId)}`;
  }
}
