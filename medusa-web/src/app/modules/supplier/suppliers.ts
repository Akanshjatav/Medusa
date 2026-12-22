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
  MANAGE_SUPPLIERS,
  Page,
  SUPPLIER_SORTS,
  SUPPLIER_STATUSES,
  SupplierApi,
  SupplierCategory,
  SupplierListItem,
  SUPPLIERS_URL,
} from './supplier-api';

/** Lists the suppliers. Page, search, status, category and sorting are in the address. */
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
  selector: 'app-suppliers',
  styles: `
    .category {
      width: 16rem;
    }
  `,
  templateUrl: './suppliers.html',
})
export class Suppliers {
  private readonly api = inject(SupplierApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  // From the address.
  readonly page = input(0, { transform: toPage });
  readonly search = input('', { transform: toText });
  readonly status = input(undefined, { transform: toSort(SUPPLIER_STATUSES) });
  readonly category = input('', { transform: toText });
  readonly sort = input(undefined, { transform: toSort(SUPPLIER_SORTS) });
  readonly direction = input(undefined, { transform: toDirection });

  protected readonly url = SUPPLIERS_URL;
  protected readonly size = 20;
  protected readonly sortColumn = computed(() => this.sort() ?? 'code');
  protected readonly sortDirection = computed(() => this.direction() ?? 'asc');
  protected readonly columns = ['code', 'name', 'category', 'contact', 'email', 'phone', 'active'];
  protected readonly suppliers = signal<Page<SupplierListItem> | undefined>(undefined);
  protected readonly categories = signal<readonly SupplierCategory[]>([]);
  protected readonly state = new ActionState();
  protected readonly mayManage = inject(AuthService).hasPermission(MANAGE_SUPPLIERS);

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
        () => void this.state.run(async () => this.suppliers.set(await this.api.suppliers(query))),
      );
    });
    void this.loadCategories();
  }

  protected open(supplier: SupplierListItem): void {
    void this.router.navigate([SUPPLIERS_URL, supplier.id]);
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
      return `No suppliers match “${this.search()}”.`;
    }
    if (this.status() || this.category()) {
      return 'No suppliers match these filters.';
    }
    return this.mayManage
      ? 'There are no suppliers yet. Create the first one with New supplier.'
      : 'There are no suppliers yet.';
  }

  private async loadCategories(): Promise<void> {
    try {
      this.categories.set(await this.api.categoryOptions());
    } catch {
      // The list still works without the category filter.
    }
  }
}
