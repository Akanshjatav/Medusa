import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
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
  CUSTOMER_SORTS,
  CUSTOMER_STATUSES,
  CustomerListItem,
  CUSTOMERS_URL,
  MANAGE_CUSTOMERS,
  Page,
  SalesApi,
} from './sales-api';

/** Lists the customers. Page, search, status and sorting are in the address. */
@Component({
  imports: [
    Icon,
    MatButtonModule,
    MatButtonToggleModule,
    MatPaginatorModule,
    MatSortModule,
    MatTableModule,
    PageHeader,
    RouterLink,
    SearchBox,
  ],
  selector: 'app-customers',
  templateUrl: './customers.html',
})
export class Customers {
  private readonly api = inject(SalesApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  // From the address.
  readonly page = input(0, { transform: toPage });
  readonly search = input('', { transform: toText });
  readonly status = input(undefined, { transform: toSort(CUSTOMER_STATUSES) });
  readonly sort = input(undefined, { transform: toSort(CUSTOMER_SORTS) });
  readonly direction = input(undefined, { transform: toDirection });

  protected readonly url = CUSTOMERS_URL;
  protected readonly size = 20;
  protected readonly sortColumn = computed(() => this.sort() ?? 'code');
  protected readonly sortDirection = computed(() => this.direction() ?? 'asc');
  protected readonly columns = ['code', 'name', 'email', 'phone', 'city', 'active'];
  protected readonly customers = signal<Page<CustomerListItem> | undefined>(undefined);
  protected readonly state = new ActionState();
  protected readonly mayManage = inject(AuthService).hasPermission(MANAGE_CUSTOMERS);

  constructor() {
    effect(() => {
      const query = {
        page: this.page(),
        size: this.size,
        search: this.search(),
        status: this.status(),
        sort: this.sortColumn(),
        direction: this.sortDirection(),
      };
      untracked(
        () => void this.state.run(async () => this.customers.set(await this.api.customers(query))),
      );
    });
  }

  protected open(customer: CustomerListItem): void {
    void this.router.navigate([CUSTOMERS_URL, customer.id]);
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
      return `No customers match “${this.search()}”.`;
    }
    if (this.status()) {
      return 'No customers match this filter.';
    }
    return this.mayManage
      ? 'There are no customers yet. Create the first one with New customer.'
      : 'There are no customers yet.';
  }
}
