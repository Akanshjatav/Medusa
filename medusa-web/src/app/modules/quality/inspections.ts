import { DatePipe, DecimalPipe } from '@angular/common';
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
  INSPECTION_SORTS,
  INSPECTION_STATUSES,
  InspectionListItem,
  INSPECTIONS_URL,
  Page,
  QualityApi,
} from './quality-api';
import { QualityStatus, sourceLabel, statusLabel } from './quality-status';

/** Lists the inspections, newest first. Page, search, filter and sorting are in the address. */
@Component({
  imports: [
    DatePipe,
    DecimalPipe,
    MatButtonModule,
    MatFormFieldModule,
    MatPaginatorModule,
    MatSelectModule,
    MatSortModule,
    MatTableModule,
    PageHeader,
    QualityStatus,
    RouterLink,
    SearchBox,
  ],
  selector: 'app-inspections',
  styles: `
    .filter {
      width: 14rem;
    }
    .amount {
      text-align: end;
    }
  `,
  templateUrl: './inspections.html',
})
export class Inspections {
  private readonly api = inject(QualityApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  // From the address.
  readonly page = input(0, { transform: toPage });
  readonly search = input('', { transform: toText });
  readonly status = input(undefined, { transform: toSort(INSPECTION_STATUSES) });
  readonly sort = input(undefined, { transform: toSort(INSPECTION_SORTS) });
  readonly direction = input(undefined, { transform: toDirection });

  protected readonly url = INSPECTIONS_URL;
  protected readonly statuses = INSPECTION_STATUSES;
  protected readonly label = statusLabel;
  protected readonly source = sourceLabel;
  protected readonly size = 20;
  protected readonly sortColumn = computed(() => this.sort() ?? 'createdAt');
  protected readonly sortDirection = computed(() => this.direction() ?? 'desc');
  protected readonly columns = [
    'number',
    'status',
    'source',
    'warehouse',
    'waiting',
    'blocked',
    'createdAt',
  ];
  protected readonly inspections = signal<Page<InspectionListItem> | undefined>(undefined);
  protected readonly state = new ActionState();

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
        () =>
          void this.state.run(async () => this.inspections.set(await this.api.inspections(query))),
      );
    });
  }

  protected open(inspection: InspectionListItem): void {
    void this.router.navigate([INSPECTIONS_URL, inspection.id]);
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
      return `No inspections match “${this.search()}”.`;
    }
    if (this.status()) {
      return 'No inspections have this status.';
    }
    return 'There are no inspections yet. Posted customer returns, and receipts of products inspected on receipt, appear here.';
  }
}
