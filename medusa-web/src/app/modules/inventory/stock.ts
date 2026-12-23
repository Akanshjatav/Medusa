import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatSortModule } from '@angular/material/sort';
import { MatTableModule } from '@angular/material/table';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { ActionState } from '../../core/ui/action-state';
import { listParams, toDirection, toPage, toSort, toText } from '../../core/ui/list-query';
import { PageHeader } from '../../core/ui/page-header';
import { Page } from './inventory-api';
import {
  ADJUST_STOCK,
  ISSUE_STOCK,
  MOVEMENTS_URL,
  RECEIVE_STOCK,
  STOCK_SORTS,
  STOCK_URL,
  StockApi,
  StockLevel,
} from './stock-api';
import { StockFilters } from './stock-filters';

/** What is in stock now, per product and warehouse. Everything shown is in the address. */
@Component({
  imports: [
    DatePipe,
    DecimalPipe,
    MatButtonModule,
    MatPaginatorModule,
    MatSortModule,
    MatTableModule,
    PageHeader,
    RouterLink,
    StockFilters,
  ],
  selector: 'app-stock',
  templateUrl: './stock.html',
})
export class Stock {
  private readonly api = inject(StockApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly auth = inject(AuthService);

  // From the address.
  readonly page = input(0, { transform: toPage });
  readonly product = input('', { transform: toText });
  readonly warehouse = input('', { transform: toText });
  readonly sort = input(undefined, { transform: toSort(STOCK_SORTS) });
  readonly direction = input(undefined, { transform: toDirection });

  protected readonly url = STOCK_URL;
  protected readonly movementsUrl = MOVEMENTS_URL;
  protected readonly sortColumn = computed(() => this.sort() ?? 'product');
  protected readonly sortDirection = computed(() => this.direction() ?? 'asc');
  protected readonly columns = [
    'product',
    'warehouse',
    'onHand',
    'reserved',
    'inspection',
    'blocked',
    'available',
    'updatedAt',
  ];
  protected readonly levels = signal<Page<StockLevel> | undefined>(undefined);
  protected readonly state = new ActionState();
  protected readonly mayReceive = this.auth.hasPermission(RECEIVE_STOCK);
  protected readonly mayIssue = this.auth.hasPermission(ISSUE_STOCK);
  protected readonly mayAdjust = this.auth.hasPermission(ADJUST_STOCK);

  constructor() {
    effect(() => {
      const query = {
        page: this.page(),
        size: 20,
        sort: this.sortColumn(),
        direction: this.sortDirection(),
        productId: this.product(),
        warehouseId: this.warehouse(),
      };
      untracked(
        () => void this.state.run(async () => this.levels.set(await this.api.levels(query))),
      );
    });
  }

  protected movementsOf(level: StockLevel) {
    return { product: level.product.id, warehouse: level.warehouse.id };
  }

  protected open(level: StockLevel): void {
    void this.router.navigate([MOVEMENTS_URL], { queryParams: this.movementsOf(level) });
  }

  protected show(change: Record<string, string | number>): void {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: listParams(change),
      queryParamsHandling: 'merge',
    });
  }

  protected emptyText(): string {
    if (this.product() || this.warehouse()) {
      return 'Nothing in stock matches these filters.';
    }
    return this.mayReceive
      ? 'Nothing is in stock yet. Bring in the first goods with Receive.'
      : 'Nothing is in stock yet.';
  }
}
