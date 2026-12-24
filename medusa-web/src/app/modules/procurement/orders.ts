import { CurrencyPipe, DatePipe } from '@angular/common';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { FormControl } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatSelectModule } from '@angular/material/select';
import { MatSortModule } from '@angular/material/sort';
import { MatTableModule } from '@angular/material/table';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { ActionState } from '../../core/ui/action-state';
import { ChoiceField } from '../../core/ui/choice-field';
import { Icon } from '../../core/ui/icon';
import { listParams, toDirection, toPage, toSort, toText } from '../../core/ui/list-query';
import { PageHeader } from '../../core/ui/page-header';
import { SearchBox } from '../../core/ui/search-box';
import {
  MANAGE_ORDERS,
  ORDER_SORTS,
  ORDER_STATUSES,
  OrderListItem,
  ORDERS_URL,
  Page,
  ProcurementApi,
} from './procurement-api';
import { ProcurementStatus, statusLabel } from './procurement-status';

/** Lists the purchase orders. Page, search, filters and sorting are in the address. */
@Component({
  imports: [
    CurrencyPipe,
    DatePipe,
    Icon,
    MatButtonModule,
    MatFormFieldModule,
    ChoiceField,
    MatPaginatorModule,
    MatSelectModule,
    MatSortModule,
    MatTableModule,
    PageHeader,
    ProcurementStatus,
    RouterLink,
    SearchBox,
  ],
  selector: 'app-purchase-orders',
  styles: `
    .filter {
      width: 14rem;
    }
    .amount {
      text-align: end;
    }
  `,
  templateUrl: './orders.html',
})
export class PurchaseOrders {
  private readonly api = inject(ProcurementApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  // From the address.
  readonly page = input(0, { transform: toPage });
  readonly search = input('', { transform: toText });
  readonly status = input(undefined, { transform: toSort(ORDER_STATUSES) });
  readonly supplier = input('', { transform: toText });
  readonly sort = input(undefined, { transform: toSort(ORDER_SORTS) });
  readonly direction = input(undefined, { transform: toDirection });

  protected readonly url = ORDERS_URL;
  protected readonly statuses = ORDER_STATUSES;
  protected readonly label = statusLabel;
  protected readonly size = 20;
  protected readonly sortColumn = computed(() => this.sort() ?? 'createdAt');
  protected readonly sortDirection = computed(() => this.direction() ?? 'desc');
  protected readonly columns = ['number', 'supplier', 'warehouse', 'expectedOn', 'total', 'status'];
  protected readonly orders = signal<Page<OrderListItem> | undefined>(undefined);
  protected readonly suppliers = this.api.suppliers;
  protected readonly supplierFilter = new FormControl('', { nonNullable: true });
  protected readonly maySeeSuppliers = inject(AuthService).hasPermission('supplier.supplier.read');
  protected readonly state = new ActionState();
  protected readonly mayManage = inject(AuthService).hasPermission(MANAGE_ORDERS);

  constructor() {
    effect(() => {
      const query = {
        page: this.page(),
        size: this.size,
        search: this.search(),
        status: this.status(),
        supplier: this.supplier(),
        sort: this.sortColumn(),
        direction: this.sortDirection(),
      };
      untracked(
        () => void this.state.run(async () => this.orders.set(await this.api.orders(query))),
      );
    });
    // The filter follows the address, for the back button and shared links.
    effect(() => this.supplierFilter.setValue(this.supplier()));
  }

  protected open(order: OrderListItem): void {
    void this.router.navigate([ORDERS_URL, order.id]);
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
      return `No purchase orders match “${this.search()}”.`;
    }
    if (this.status() || this.supplier()) {
      return 'No purchase orders match these filters.';
    }
    return this.mayManage
      ? 'There are no purchase orders yet. Create the first one with New order.'
      : 'There are no purchase orders yet.';
  }
}
