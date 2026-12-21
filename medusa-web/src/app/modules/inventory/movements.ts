import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatTableModule } from '@angular/material/table';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { ActionState } from '../../core/ui/action-state';
import { listParams, toPage, toText } from '../../core/ui/list-query';
import { PageHeader } from '../../core/ui/page-header';
import { Page } from './inventory-api';
import { STOCK_DOCUMENTS_URL, StockApi, StockMovement, TYPE_LABELS } from './stock-api';
import { StockFilters } from './stock-filters';

/** Anything that is not a date such as 2026-12-21 is left out. */
function toDate(value: unknown): string {
  return typeof value === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(value) ? value : '';
}

/** Every stock change, newest first. Filters and page are in the address. */
@Component({
  imports: [
    DatePipe,
    DecimalPipe,
    MatFormFieldModule,
    MatInputModule,
    MatPaginatorModule,
    MatTableModule,
    PageHeader,
    RouterLink,
    StockFilters,
  ],
  selector: 'app-movements',
  styles: `
    .date {
      width: 11rem;
    }
  `,
  templateUrl: './movements.html',
})
export class Movements {
  private readonly api = inject(StockApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  // From the address.
  readonly page = input(0, { transform: toPage });
  readonly product = input('', { transform: toText });
  readonly warehouse = input('', { transform: toText });
  readonly from = input('', { transform: toDate });
  readonly to = input('', { transform: toDate });

  protected readonly documentsUrl = STOCK_DOCUMENTS_URL;
  protected readonly typeLabels: Record<string, string> = TYPE_LABELS;
  protected readonly columns = ['postingDate', 'product', 'warehouse', 'quantity', 'document'];
  protected readonly movements = signal<Page<StockMovement> | undefined>(undefined);
  protected readonly state = new ActionState();

  constructor() {
    effect(() => {
      const query = {
        page: this.page(),
        size: 20,
        direction: 'desc' as const,
        productId: this.product(),
        warehouseId: this.warehouse(),
        from: this.from(),
        to: this.to(),
      };
      untracked(
        () => void this.state.run(async () => this.movements.set(await this.api.movements(query))),
      );
    });
  }

  protected open(movement: StockMovement): void {
    void this.router.navigate([STOCK_DOCUMENTS_URL, movement.documentId]);
  }

  protected show(change: Record<string, string | number>): void {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: listParams(change),
      queryParamsHandling: 'merge',
    });
  }

  protected emptyText(): string {
    return this.product() || this.warehouse() || this.from() || this.to()
      ? 'No movements match these filters.'
      : 'Stock has not moved yet.';
  }
}
