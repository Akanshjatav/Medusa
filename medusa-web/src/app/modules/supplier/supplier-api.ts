import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { APP_CONFIG } from '../../core/config/app-config';
import { Direction } from '../../core/ui/list-query';

export const READ_SUPPLIERS = 'supplier.supplier.read';
export const MANAGE_SUPPLIERS = 'supplier.supplier.manage';

/** Where the pages live, as registered in the manifest. */
export const SUPPLIERS_URL = '/apps/supplier/suppliers';
export const SUPPLIER_CATEGORIES_URL = '/apps/supplier/categories';

/** Where Inventory shows a product; the supplier pages only link there. */
export const PRODUCT_URL = '/apps/inventory/products';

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

export interface SupplierCategory {
  readonly id: string;
  readonly code: string;
  readonly name: string;
  readonly description: string | null;
  readonly createdAt: string;
  readonly updatedAt: string;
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

export interface SupplierListItem {
  readonly id: string;
  readonly code: string;
  readonly name: string;
  readonly category: CategoryReference | null;
  readonly contactName: string | null;
  readonly email: string | null;
  readonly phone: string | null;
  readonly active: boolean;
}

export interface Supplier extends SupplierListItem {
  readonly address: string | null;
  readonly taxNumber: string | null;
  /** Days the organization has to pay an invoice. */
  readonly paymentTermsDays: number | null;
  readonly notes: string | null;
  /** How many products the supplier sells. */
  readonly productCount: number;
  readonly createdAt: string;
  readonly updatedAt: string;
  readonly createdBy: string;
}

/** Everything but the code; empty texts are sent as they are and saved as empty. */
export interface SupplierChanges {
  readonly name: string;
  readonly categoryId: string | null;
  readonly contactName: string;
  readonly email: string;
  readonly phone: string;
  readonly address: string;
  readonly taxNumber: string;
  readonly paymentTermsDays: number | null;
  readonly notes: string;
}

export interface NewSupplier extends SupplierChanges {
  readonly code: string;
}

export const SUPPLIER_SORTS = ['code', 'name', 'active', 'createdAt'] as const;
export type SupplierSort = (typeof SUPPLIER_SORTS)[number];

export const SUPPLIER_STATUSES = ['active', 'inactive'] as const;
export type SupplierStatus = (typeof SUPPLIER_STATUSES)[number];

export interface SupplierQuery extends ListQuery<SupplierSort> {
  /** Undefined for all suppliers. */
  readonly status: SupplierStatus | undefined;
  /** Empty for every category. */
  readonly category: string;
}

export interface Reference {
  readonly id: string;
  readonly code: string;
  readonly name: string;
}

/** A product as Inventory shows it; code and name are null when Inventory no longer has it. */
export interface ProductReference {
  readonly id: string;
  readonly code: string | null;
  readonly name: string | null;
  readonly active: boolean;
}

export interface SuppliedProduct {
  readonly supplier: Reference & { readonly active: boolean };
  readonly product: ProductReference;
  readonly supplierProductCode: string | null;
  readonly leadTimeDays: number | null;
  /** Null for the product's base unit. */
  readonly purchaseUnit: Reference | null;
  readonly note: string | null;
  readonly updatedAt: string;
}

export interface SuppliedProductChanges {
  readonly supplierProductCode: string;
  readonly leadTimeDays: number | null;
  readonly purchaseUnitId: string | null;
  readonly note: string;
}

/** What the product dialog needs to know about a product, from Inventory. */
export interface ProductChoice {
  readonly id: string;
  readonly code: string;
  readonly name: string;
}

export interface ProductUnits {
  readonly baseUnit: Reference;
  readonly units: readonly { readonly unit: Reference; readonly factor: number }[];
}

/** The suppliers of the logged-in user's organization. */
@Injectable({ providedIn: 'root' })
export class SupplierApi {
  private readonly http = inject(HttpClient);
  private readonly base = inject(APP_CONFIG).apiBaseUrl;
  private readonly url = `${this.base}/api/v1/supplier`;

  suppliers({ status, category, ...query }: SupplierQuery): Promise<Page<SupplierListItem>> {
    return this.list<SupplierListItem>('suppliers', query, {
      ...(status ? { active: status === 'active' } : {}),
      ...(category ? { categoryId: category } : {}),
    });
  }

  supplier(id: string): Promise<Supplier> {
    return firstValueFrom(this.http.get<Supplier>(this.at('suppliers', id)));
  }

  createSupplier(supplier: NewSupplier): Promise<Supplier> {
    return firstValueFrom(this.http.post<Supplier>(`${this.url}/suppliers`, supplier));
  }

  updateSupplier(id: string, changes: SupplierChanges): Promise<Supplier> {
    return firstValueFrom(this.http.put<Supplier>(this.at('suppliers', id), changes));
  }

  change(id: string, operation: 'activate' | 'deactivate'): Promise<Supplier> {
    return firstValueFrom(
      this.http.post<Supplier>(`${this.at('suppliers', id)}/${operation}`, null),
    );
  }

  products(supplierId: string): Promise<readonly SuppliedProduct[]> {
    return firstValueFrom(
      this.http.get<SuppliedProduct[]>(`${this.at('suppliers', supplierId)}/products`),
    );
  }

  saveProduct(
    supplierId: string,
    productId: string,
    changes: SuppliedProductChanges,
  ): Promise<SuppliedProduct> {
    return firstValueFrom(
      this.http.put<SuppliedProduct>(this.productAt(supplierId, productId), changes),
    );
  }

  removeProduct(supplierId: string, productId: string): Promise<void> {
    return firstValueFrom(this.http.delete<void>(this.productAt(supplierId, productId)));
  }

  /** The suppliers that sell a product, by supplier code. */
  suppliersOf(productId: string): Promise<readonly SuppliedProduct[]> {
    return firstValueFrom(
      this.http.get<SuppliedProduct[]>(`${this.url}/product-suppliers`, { params: { productId } }),
    );
  }

  categories(query: ListQuery<CategorySort>): Promise<Page<SupplierCategory>> {
    return this.list<SupplierCategory>('categories', query, {});
  }

  category(id: string): Promise<SupplierCategory> {
    return firstValueFrom(this.http.get<SupplierCategory>(this.at('categories', id)));
  }

  createCategory(category: NewCategory): Promise<SupplierCategory> {
    return firstValueFrom(this.http.post<SupplierCategory>(`${this.url}/categories`, category));
  }

  updateCategory(id: string, changes: CategoryChanges): Promise<SupplierCategory> {
    return firstValueFrom(this.http.put<SupplierCategory>(this.at('categories', id), changes));
  }

  /** The first 100 categories, by code, for choice lists. */
  async categoryOptions(): Promise<readonly SupplierCategory[]> {
    const all = { page: 0, size: 100, search: '', sort: 'code', direction: 'asc' } as const;
    return (await this.categories(all)).items;
  }

  /** Active products of Inventory whose code or name contains the text; needs its read permission. */
  async findProducts(search: string): Promise<Page<ProductChoice>> {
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

  private list<T>(
    path: string,
    { page, size, search, sort, direction }: ListQuery<string>,
    extra: Record<string, string | boolean>,
  ): Promise<Page<T>> {
    const params = { page, size, sort, direction, ...(search ? { search } : {}), ...extra };
    return firstValueFrom(this.http.get<Page<T>>(`${this.url}/${path}`, { params }));
  }

  private at(path: string, id: string): string {
    return `${this.url}/${path}/${encodeURIComponent(id)}`;
  }

  private productAt(supplierId: string, productId: string): string {
    return `${this.at('suppliers', supplierId)}/products/${encodeURIComponent(productId)}`;
  }
}
