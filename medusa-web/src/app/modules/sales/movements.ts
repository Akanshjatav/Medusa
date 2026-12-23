import { DatePipe } from '@angular/common';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatSelectModule } from '@angular/material/select';
import { MatSortModule } from '@angular/material/sort';
import { MatTableModule } from '@angular/material/table';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { ActionState } from '../../core/ui/action-state';
import { listParams, toDirection, toPage, toSort, toText } from '../../core/ui/list-query';
import { PageHeader } from '../../core/ui/page-header';
import { SearchBox } from '../../core/ui/search-box';
import {
  MOVEMENT_SORTS,
  MOVEMENT_STATUSES,
  MovementKind,
  MovementListItem,
  ORDERS_URL,
  SalesOrderApi,
} from './order-api';
import { MOVEMENT_TEXTS } from './movement-texts';
import { Page } from './sales-api';
import { SalesStatus, statusLabel } from './sales-status';

/**
 * Lists the dispatches or the customer returns. New ones start from an order, so there is no New
 * button here. Page, search, filters and sorting are in the address.
 */
@Component({
  imports: [
    DatePipe,
    MatFormFieldModule,
    MatPaginatorModule,
    MatSelectModule,
    MatSortModule,
    MatTableModule,
    PageHeader,
    RouterLink,
    SalesStatus,
    SearchBox,
  ],
  selector: 'app-sales-movements',
  styles: `
    .filter {
      width: 14rem;
    }
  `,
  templateUrl: './movements.html',
})
export class SalesMovements {
  private readonly api = inject(SalesOrderApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  /** From the route. */
  readonly kind = input.required<MovementKind>();
  // From the address.
  readonly page = input(0, { transform: toPage });
  readonly search = input('', { transform: toText });
  readonly status = input(undefined, { transform: toSort(MOVEMENT_STATUSES) });
  readonly order = input('', { transform: toText });
  readonly sort = input(undefined, { transform: toSort(MOVEMENT_SORTS) });
  readonly direction = input(undefined, { transform: toDirection });

  protected readonly texts = computed(() => MOVEMENT_TEXTS[this.kind()]);
  protected readonly ordersUrl = ORDERS_URL;
  protected readonly statuses = MOVEMENT_STATUSES;
  protected readonly label = statusLabel;
  protected readonly size = 20;
  protected readonly sortColumn = computed(() => this.sort() ?? 'createdAt');
  protected readonly sortDirection = computed(() => this.direction() ?? 'desc');
  protected readonly columns = computed(() => [
    'number',
    'order',
    'customer',
    this.kind() === 'dispatch' ? 'carrierReference' : 'reason',
    'postingDate',
    'status',
  ]);
  protected readonly items = signal<Page<MovementListItem> | undefined>(undefined);
  protected readonly state = new ActionState();

  constructor() {
    effect(() => {
      const kind = this.kind();
      const query = {
        page: this.page(),
        size: this.size,
        search: this.search(),
        status: this.status(),
        order: this.order(),
        sort: this.sortColumn(),
        direction: this.sortDirection(),
      };
      untracked(
        () =>
          void this.state.run(async () => this.items.set(await this.api.movements(kind, query))),
      );
    });
  }

  protected open(item: MovementListItem): void {
    void this.router.navigate([this.texts().url, item.id]);
  }

  protected show(change: Record<string, string | number>): void {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: listParams(change),
      queryParamsHandling: 'merge',
    });
  }

  protected emptyText(): string {
    const many = this.texts().many.toLowerCase();
    if (this.search()) {
      return `No ${many} match “${this.search()}”.`;
    }
    if (this.status() || this.order()) {
      return `No ${many} match these filters.`;
    }
    return `There are no ${many} yet. They are made from a sales order.`;
  }
}
