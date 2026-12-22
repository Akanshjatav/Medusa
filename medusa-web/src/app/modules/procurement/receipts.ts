import { DatePipe } from '@angular/common';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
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
  RECEIPT_SORTS,
  RECEIPT_STATUSES,
  ReceiptListItem,
  ORDERS_URL,
  RECEIPTS_URL,
  Page,
  ProcurementApi,
} from './procurement-api';
import { ProcurementStatus, statusLabel } from './procurement-status';

/** Lists the goods receipts. Page, search, filters and sorting are in the address. */
@Component({
  imports: [
    DatePipe,
    MatButtonModule,
    MatFormFieldModule,
    MatPaginatorModule,
    MatSelectModule,
    MatSortModule,
    MatTableModule,
    PageHeader,
    ProcurementStatus,
    RouterLink,
    SearchBox,
  ],
  selector: 'app-goods-receipts',
  styles: `
    .filter {
      width: 14rem;
    }
  `,
  templateUrl: './receipts.html',
})
export class GoodsReceipts {
  private readonly api = inject(ProcurementApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  // From the address.
  readonly page = input(0, { transform: toPage });
  readonly search = input('', { transform: toText });
  readonly status = input(undefined, { transform: toSort(RECEIPT_STATUSES) });
  /** A purchase order's ID. */
  readonly order = input('', { transform: toText });
  readonly sort = input(undefined, { transform: toSort(RECEIPT_SORTS) });
  readonly direction = input(undefined, { transform: toDirection });

  protected readonly url = RECEIPTS_URL;
  protected readonly ordersUrl = ORDERS_URL;
  protected readonly statuses = RECEIPT_STATUSES;
  protected readonly label = statusLabel;
  protected readonly size = 20;
  protected readonly sortColumn = computed(() => this.sort() ?? 'createdAt');
  protected readonly sortDirection = computed(() => this.direction() ?? 'desc');
  protected readonly columns = [
    'number',
    'order',
    'supplier',
    'warehouse',
    'deliveryNote',
    'postingDate',
    'status',
  ];
  protected readonly receipts = signal<Page<ReceiptListItem> | undefined>(undefined);
  protected readonly state = new ActionState();

  constructor() {
    effect(() => {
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
        () => void this.state.run(async () => this.receipts.set(await this.api.receipts(query))),
      );
    });
  }

  protected open(receipt: ReceiptListItem): void {
    void this.router.navigate([RECEIPTS_URL, receipt.id]);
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
      return `No goods receipts match “${this.search()}”.`;
    }
    if (this.status() || this.order()) {
      return 'No goods receipts match these filters.';
    }
    return 'There are no goods receipts yet. Receive goods from a purchase order sent to the supplier.';
  }
}
