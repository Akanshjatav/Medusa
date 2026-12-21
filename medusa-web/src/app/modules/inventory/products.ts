import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatSelectModule } from '@angular/material/select';
import { MatSortModule } from '@angular/material/sort';
import { MatTableModule } from '@angular/material/table';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { ActionState } from '../../core/ui/action-state';
import { Icon } from '../../core/ui/icon';
import { listParams, toDirection, toPage, toSort, toText } from '../../core/ui/list-query';
import { PageHeader } from '../../core/ui/page-header';
import { SearchBox } from '../../core/ui/search-box';
import {
  Category,
  InventoryApi,
  MANAGE_CATALOG,
  Page,
  PRODUCT_SORTS,
  PRODUCT_STATUSES,
  ProductListItem,
  PRODUCTS_URL,
} from './inventory-api';

/** Lists the products. Page, search, status, category and sorting are in the address. */
@Component({
  imports: [
    Icon,
    MatButtonModule,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatPaginatorModule,
    MatSelectModule,
    MatSortModule,
    MatTableModule,
    PageHeader,
    RouterLink,
    SearchBox,
  ],
  selector: 'app-products',
  styles: `
    .category {
      width: 16rem;
    }
  `,
  templateUrl: './products.html',
})
export class Products {
  private readonly api = inject(InventoryApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  // From the address.
  readonly page = input(0, { transform: toPage });
  readonly search = input('', { transform: toText });
  readonly status = input(undefined, { transform: toSort(PRODUCT_STATUSES) });
  readonly category = input('', { transform: toText });
  readonly sort = input(undefined, { transform: toSort(PRODUCT_SORTS) });
  readonly direction = input(undefined, { transform: toDirection });

  protected readonly url = PRODUCTS_URL;
  protected readonly size = 20;
  protected readonly sortColumn = computed(() => this.sort() ?? 'code');
  protected readonly sortDirection = computed(() => this.direction() ?? 'asc');
  protected readonly columns = ['code', 'name', 'category', 'baseUnit', 'active'];
  protected readonly products = signal<Page<ProductListItem> | undefined>(undefined);
  protected readonly categories = signal<readonly Category[]>([]);
  protected readonly state = new ActionState();
  protected readonly mayManage = inject(AuthService).hasPermission(MANAGE_CATALOG);

  constructor() {
    effect(() => {
      const query = {
        page: this.page(),
        size: this.size,
        search: this.search(),
        status: this.status(),
        category: this.category(),
        sort: this.sortColumn(),
        direction: this.sortDirection(),
      };
      untracked(
        () => void this.state.run(async () => this.products.set(await this.api.products(query))),
      );
    });
    void this.loadCategories();
  }

  protected open(product: ProductListItem): void {
    void this.router.navigate([PRODUCTS_URL, product.id]);
  }

  protected show(change: Record<string, string | number>): void {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: listParams(change),
      queryParamsHandling: 'merge',
    });
  }

  protected emptyText(): string {
    if (this.search()) {
      return `No products match “${this.search()}”.`;
    }
    if (this.status() || this.category()) {
      return 'No products match these filters.';
    }
    return this.mayManage
      ? 'There are no products yet. Create the first one with New product.'
      : 'There are no products yet.';
  }

  private async loadCategories(): Promise<void> {
    try {
      this.categories.set((await this.api.options()).categories);
    } catch {
      // The list still works without the category filter.
    }
  }
}
