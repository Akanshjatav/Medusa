import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { APP_CONFIG } from '../../core/config/app-config';
import { Direction } from '../../core/ui/list-query';

export const READ_WAREHOUSES = 'warehouse.warehouse.read';
export const MANAGE_WAREHOUSES = 'warehouse.warehouse.manage';

/** Where the pages live, as registered in the manifest. */
export const WAREHOUSES_URL = '/apps/warehouse/warehouses';

export interface Warehouse {
  readonly id: string;
  /** Upper case, unique in the organization, never changes. */
  readonly code: string;
  readonly name: string;
  readonly description: string | null;
  readonly active: boolean;
  readonly createdAt: string;
  readonly updatedAt: string;
  /** ID of the user who created the warehouse. */
  readonly createdBy: string;
}

export const WAREHOUSE_SORTS = ['code', 'name', 'active', 'createdAt'] as const;
export type WarehouseSort = (typeof WAREHOUSE_SORTS)[number];

export const WAREHOUSE_STATUSES = ['active', 'inactive'] as const;
export type WarehouseStatus = (typeof WAREHOUSE_STATUSES)[number];

export interface WarehouseQuery {
  readonly page: number;
  readonly size: number;
  readonly search: string;
  /** Undefined for all warehouses. */
  readonly status: WarehouseStatus | undefined;
  readonly sort: WarehouseSort;
  readonly direction: Direction;
}

export interface WarehousePage {
  readonly items: readonly Warehouse[];
  readonly page: number;
  readonly size: number;
  readonly totalItems: number;
}

export interface WarehouseChanges {
  readonly name: string;
  readonly description: string;
}

export interface NewWarehouse extends WarehouseChanges {
  readonly code: string;
}

/** The warehouses of the logged-in user's organization. */
@Injectable({ providedIn: 'root' })
export class WarehouseApi {
  private readonly http = inject(HttpClient);
  private readonly url = `${inject(APP_CONFIG).apiBaseUrl}/api/v1/warehouse/warehouses`;

  list({ page, size, search, status, sort, direction }: WarehouseQuery): Promise<WarehousePage> {
    const params = {
      page,
      size,
      sort,
      direction,
      ...(search ? { search } : {}),
      ...(status ? { active: status === 'active' } : {}),
    };
    return firstValueFrom(this.http.get<WarehousePage>(this.url, { params }));
  }

  get(id: string): Promise<Warehouse> {
    return firstValueFrom(this.http.get<Warehouse>(this.at(id)));
  }

  create(warehouse: NewWarehouse): Promise<Warehouse> {
    return firstValueFrom(this.http.post<Warehouse>(this.url, warehouse));
  }

  update(id: string, changes: WarehouseChanges): Promise<Warehouse> {
    return firstValueFrom(this.http.put<Warehouse>(this.at(id), changes));
  }

  change(id: string, operation: 'activate' | 'deactivate'): Promise<Warehouse> {
    return firstValueFrom(this.http.post<Warehouse>(`${this.at(id)}/${operation}`, null));
  }

  private at(id: string): string {
    return `${this.url}/${encodeURIComponent(id)}`;
  }
}
