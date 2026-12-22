import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { CustomValues } from '../../core/metadata/custom-fields';
import { APP_CONFIG } from '../../core/config/app-config';
import { Direction } from '../../core/ui/list-query';

export const READ_CATALOG = 'inventory.catalog.read';
export const MANAGE_CATALOG = 'inventory.catalog.manage';

/** Where the pages live, as registered in the manifest. */
export const PRODUCTS_URL = '/apps/inventory/products';
export const CATEGORIES_URL = '/apps/inventory/categories';
export const UNITS_URL = '/apps/inventory/units';

/** Most options a choice list loads at once; the backend allows no more per page. */
export const MAX_OPTIONS = 100;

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

export interface Unit {
  readonly id: string;
  /** Upper case, unique in the organization, never changes. */
  readonly code: string;
  readonly name: string;
  /** Decimals a quantity in this unit may have; 0 for whole pieces. Never changes. */
  readonly decimalPlaces: number;
  readonly createdAt: string;
  readonly updatedAt: string;
  readonly createdBy: string;
}

export interface UnitReference {
  readonly id: string;
  readonly code: string;
  readonly name: string;
  readonly decimalPlaces: number;
}

export const UNIT_SORTS = ['code', 'name', 'decimalPlaces', 'createdAt'] as const;
export type UnitSort = (typeof UNIT_SORTS)[number];

export interface NewUnit {
  readonly code: string;
  readonly name: string;
  readonly decimalPlaces: number;
}

export interface Category {
  readonly id: string;
  /** Upper case, unique in the organization, never changes. */
  readonly code: string;
  readonly name: string;
  readonly description: string | null;
  readonly createdAt: string;
  readonly updatedAt: string;
  readonly createdBy: string;
}

export interface CategoryReference {
  readonly id: string;
  readonly code: string;
  readonly name: string;
}

export const CATEGORY_SORTS = ['code', 'name', 'createdAt'] as const;
export type CategorySort = (typeof CATEGORY_SORTS)[number];

export interface CategoryChanges {
  readonly name: string;
  readonly description: string;
}

export interface NewCategory extends CategoryChanges {
  readonly code: string;
}

export interface WarehouseReference {
  readonly id: string;
  readonly code: string;
  readonly name: string;
  readonly active: boolean;
}

export interface ProductUnit {
  readonly unit: UnitReference;
  /** Base units in one `unit`. */
  readonly factor: number;
}

export interface Product {
  readonly id: string;
  /** Upper case, unique in the organization, never changes. */
  readonly code: string;
  readonly name: string;
  readonly description: string | null;
  readonly active: boolean;
  readonly category: CategoryReference | null;
  /** Stock is counted in this unit. Never changes. */
  readonly baseUnit: UnitReference;
  /** Its `active` is false once the warehouse was deactivated. */
  readonly defaultWarehouse: WarehouseReference | null;
  readonly units: readonly ProductUnit[];
  /** Values of the published custom fields, by key; fields without a value are left out. */
  readonly customAttributes: CustomValues;
  readonly createdAt: string;
  readonly updatedAt: string;
  readonly createdBy: string;
}

export interface ProductListItem {
  readonly id: string;
  readonly code: string;
  readonly name: string;
  readonly active: boolean;
  readonly category: CategoryReference | null;
  readonly baseUnit: UnitReference;
  readonly customAttributes: CustomValues;
}

export const PRODUCT_SORTS = ['code', 'name', 'active', 'createdAt'] as const;
export type ProductSort = (typeof PRODUCT_SORTS)[number];

export const PRODUCT_STATUSES = ['active', 'inactive'] as const;
export type ProductStatus = (typeof PRODUCT_STATUSES)[number];

export interface ProductQuery extends ListQuery<ProductSort> {
  /** Undefined for all products. */
  readonly status: ProductStatus | undefined;
  /** Empty for every category. */
  readonly category: string;
}

export interface ProductChanges {
  readonly name: string;
  readonly description: string;
  readonly categoryId: string | null;
  readonly defaultWarehouseId: string | null;
  /** The complete list of other units. */
  readonly units: readonly { readonly unitId: string; readonly factor: string }[];
  /** Values of every published custom field; one left out loses its value. */
  readonly customAttributes: Readonly<Record<string, string | boolean>>;
}

export interface NewProduct extends ProductChanges {
  readonly code: string;
  readonly baseUnitId: string;
}

/** The kind of record products are, for custom fields. */
export const PRODUCT_ENTITY = 'inventory.product';

/** The product catalog of the logged-in user's organization. */
@Injectable({ providedIn: 'root' })
export class InventoryApi {
  private readonly http = inject(HttpClient);
  private readonly base = inject(APP_CONFIG).apiBaseUrl;
  private readonly url = `${this.base}/api/v1/inventory`;

  units(query: ListQuery<UnitSort>): Promise<Page<Unit>> {
    return this.list<Unit>('units', query, {});
  }

  unit(id: string): Promise<Unit> {
    return firstValueFrom(this.http.get<Unit>(this.at('units', id)));
  }

  createUnit(unit: NewUnit): Promise<Unit> {
    return firstValueFrom(this.http.post<Unit>(`${this.url}/units`, unit));
  }

  renameUnit(id: string, name: string): Promise<Unit> {
    return firstValueFrom(this.http.put<Unit>(this.at('units', id), { name }));
  }

  categories(query: ListQuery<CategorySort>): Promise<Page<Category>> {
    return this.list<Category>('categories', query, {});
  }

  category(id: string): Promise<Category> {
    return firstValueFrom(this.http.get<Category>(this.at('categories', id)));
  }

  createCategory(category: NewCategory): Promise<Category> {
    return firstValueFrom(this.http.post<Category>(`${this.url}/categories`, category));
  }

  updateCategory(id: string, changes: CategoryChanges): Promise<Category> {
    return firstValueFrom(this.http.put<Category>(this.at('categories', id), changes));
  }

  products({ status, category, ...query }: ProductQuery): Promise<Page<ProductListItem>> {
    return this.list<ProductListItem>('products', query, {
      ...(status ? { active: status === 'active' } : {}),
      ...(category ? { categoryId: category } : {}),
    });
  }

  product(id: string): Promise<Product> {
    return firstValueFrom(this.http.get<Product>(this.at('products', id)));
  }

  createProduct(product: NewProduct): Promise<Product> {
    return firstValueFrom(this.http.post<Product>(`${this.url}/products`, product));
  }

  updateProduct(id: string, changes: ProductChanges): Promise<Product> {
    return firstValueFrom(this.http.put<Product>(this.at('products', id), changes));
  }

  changeProduct(id: string, operation: 'activate' | 'deactivate'): Promise<Product> {
    return firstValueFrom(this.http.post<Product>(`${this.at('products', id)}/${operation}`, null));
  }

  /** The first {@link MAX_OPTIONS} units and categories, by code, for choice lists. */
  async options(): Promise<{ units: readonly Unit[]; categories: readonly Category[] }> {
    const all = { page: 0, size: MAX_OPTIONS, search: '', direction: 'asc' as const };
    const [units, categories] = await Promise.all([
      this.units({ ...all, sort: 'code' }),
      this.categories({ ...all, sort: 'code' }),
    ]);
    return { units: units.items, categories: categories.items };
  }

  /**
   * Active warehouses for the default-warehouse choice, read from Warehouse's own API. Undefined
   * when the user may not read warehouses.
   */
  activeWarehouses(): Promise<readonly WarehouseReference[] | undefined> {
    return this.warehouses({ active: true });
  }

  /** Also inactive warehouses, which may still hold stock. Undefined as for active ones. */
  async warehouses(
    filters: Record<string, boolean> = {},
  ): Promise<readonly WarehouseReference[] | undefined> {
    try {
      const page = await firstValueFrom(
        this.http.get<Page<WarehouseReference>>(`${this.base}/api/v1/warehouse/warehouses`, {
          params: { page: 0, size: MAX_OPTIONS, sort: 'code', direction: 'asc', ...filters },
        }),
      );
      return page.items;
    } catch {
      return undefined;
    }
  }

  private list<T>(
    resource: string,
    { page, size, search, sort, direction }: ListQuery<string>,
    filters: Record<string, string | boolean>,
  ): Promise<Page<T>> {
    const params = { page, size, sort, direction, ...(search ? { search } : {}), ...filters };
    return firstValueFrom(this.http.get<Page<T>>(`${this.url}/${resource}`, { params }));
  }

  private at(resource: string, id: string): string {
    return `${this.url}/${resource}/${encodeURIComponent(id)}`;
  }
}
