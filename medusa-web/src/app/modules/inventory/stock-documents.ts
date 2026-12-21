import { DatePipe } from '@angular/common';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatSelectModule } from '@angular/material/select';
import { MatSortModule } from '@angular/material/sort';
import { MatTableModule } from '@angular/material/table';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { ActionState } from '../../core/ui/action-state';
import { listParams, toDirection, toPage, toSort, toText } from '../../core/ui/list-query';
import { PageHeader } from '../../core/ui/page-header';
import { Page } from './inventory-api';
import {
  DOCUMENT_SORTS,
  DOCUMENT_STATUSES,
  DOCUMENT_TYPES,
  STOCK_DOCUMENTS_URL,
  StockApi,
  StockDocumentListItem,
  TYPE_LABELS,
} from './stock-api';
import { StockFilters } from './stock-filters';
import { StockStatus } from './stock-status';

/** Receipts, issues, adjustments and reversals, newest first. Everything shown is in the address. */
@Component({
  imports: [
    DatePipe,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatPaginatorModule,
    MatSelectModule,
    MatSortModule,
    MatTableModule,
    PageHeader,
    RouterLink,
    StockFilters,
    StockStatus,
  ],
  selector: 'app-stock-documents',
  styles: `
    .type {
      width: 11rem;
    }
  `,
  templateUrl: './stock-documents.html',
})
export class StockDocuments {
  private readonly api = inject(StockApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  // From the address.
  readonly page = input(0, { transform: toPage });
  readonly status = input(undefined, { transform: toSort(DOCUMENT_STATUSES) });
  readonly type = input(undefined, { transform: toSort(DOCUMENT_TYPES) });
  readonly warehouse = input('', { transform: toText });
  readonly sort = input(undefined, { transform: toSort(DOCUMENT_SORTS) });
  readonly direction = input(undefined, { transform: toDirection });

  protected readonly url = STOCK_DOCUMENTS_URL;
  protected readonly types = DOCUMENT_TYPES;
  protected readonly typeLabels: Record<string, string> = TYPE_LABELS;
  protected readonly sortColumn = computed(() => this.sort() ?? 'createdAt');
  protected readonly sortDirection = computed(() => this.direction() ?? 'desc');
  protected readonly columns = [
    'type',
    'reference',
    'warehouse',
    'status',
    'postingDate',
    'createdAt',
  ];
  protected readonly documents = signal<Page<StockDocumentListItem> | undefined>(undefined);
  protected readonly state = new ActionState();

  constructor() {
    effect(() => {
      const query = {
        page: this.page(),
        size: 20,
        sort: this.sortColumn(),
        direction: this.sortDirection(),
        status: this.status() ?? '',
        type: this.type() ?? '',
        warehouseId: this.warehouse(),
      };
      untracked(
        () => void this.state.run(async () => this.documents.set(await this.api.documents(query))),
      );
    });
  }

  protected open(document: StockDocumentListItem): void {
    void this.router.navigate([STOCK_DOCUMENTS_URL, document.id]);
  }

  protected show(change: Record<string, string | number>): void {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: listParams(change),
      queryParamsHandling: 'merge',
    });
  }

  protected emptyText(): string {
    return this.status() || this.type() || this.warehouse()
      ? 'No stock documents match these filters.'
      : 'There are no stock documents yet.';
  }
}
