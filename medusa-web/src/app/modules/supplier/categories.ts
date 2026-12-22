import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatPaginatorModule } from '@angular/material/paginator';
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
  SupplierApi,
  MANAGE_SUPPLIERS,
  Page,
  SupplierCategory,
  CATEGORY_SORTS,
  SUPPLIER_CATEGORIES_URL,
} from './supplier-api';

/** Lists the supplier categories. Page, search and sorting are in the address. */
@Component({
  imports: [
    Icon,
    MatButtonModule,
    MatPaginatorModule,
    MatSortModule,
    MatTableModule,
    PageHeader,
    RouterLink,
    SearchBox,
  ],
  selector: 'app-supplier-categories',
  templateUrl: './categories.html',
})
export class SupplierCategories {
  private readonly api = inject(SupplierApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  // From the address.
  readonly page = input(0, { transform: toPage });
  readonly search = input('', { transform: toText });
  readonly sort = input(undefined, { transform: toSort(CATEGORY_SORTS) });
  readonly direction = input(undefined, { transform: toDirection });

  protected readonly url = SUPPLIER_CATEGORIES_URL;
  protected readonly size = 20;
  protected readonly sortColumn = computed(() => this.sort() ?? 'code');
  protected readonly sortDirection = computed(() => this.direction() ?? 'asc');
  protected readonly columns = ['code', 'name'];
  protected readonly categories = signal<Page<SupplierCategory> | undefined>(undefined);
  protected readonly state = new ActionState();
  protected readonly mayManage = inject(AuthService).hasPermission(MANAGE_SUPPLIERS);

  constructor() {
    effect(() => {
      const query = {
        page: this.page(),
        size: this.size,
        search: this.search(),
        sort: this.sortColumn(),
        direction: this.sortDirection(),
      };
      untracked(
        () =>
          void this.state.run(async () => this.categories.set(await this.api.categories(query))),
      );
    });
  }

  protected open(category: SupplierCategory): void {
    void this.router.navigate([SUPPLIER_CATEGORIES_URL, category.id]);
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
      return `No categories match “${this.search()}”.`;
    }
    return this.mayManage
      ? 'There are no categories yet. Create the first one with New category.'
      : 'There are no categories yet.';
  }
}
