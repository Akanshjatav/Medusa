import { DatePipe } from '@angular/common';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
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
  REQUEST_PURCHASES,
  REQUISITION_SORTS,
  REQUISITION_STATUSES,
  RequisitionListItem,
  REQUISITIONS_URL,
  Page,
  ProcurementApi,
} from './procurement-api';
import { ProcurementStatus, statusLabel } from './procurement-status';

/** Lists the purchase requisitions. Page, search, filters and sorting are in the address. */
@Component({
  imports: [
    DatePipe,
    Icon,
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
  selector: 'app-requisitions',
  styles: `
    .filter {
      width: 14rem;
    }
  `,
  templateUrl: './requisitions.html',
})
export class Requisitions {
  private readonly api = inject(ProcurementApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  // From the address.
  readonly page = input(0, { transform: toPage });
  readonly search = input('', { transform: toText });
  readonly status = input(undefined, { transform: toSort(REQUISITION_STATUSES) });
  readonly sort = input(undefined, { transform: toSort(REQUISITION_SORTS) });
  readonly direction = input(undefined, { transform: toDirection });

  protected readonly url = REQUISITIONS_URL;
  protected readonly statuses = REQUISITION_STATUSES;
  protected readonly label = statusLabel;
  protected readonly size = 20;
  protected readonly sortColumn = computed(() => this.sort() ?? 'createdAt');
  protected readonly sortDirection = computed(() => this.direction() ?? 'desc');
  protected readonly columns = ['number', 'warehouse', 'neededBy', 'lines', 'status'];
  protected readonly requisitions = signal<Page<RequisitionListItem> | undefined>(undefined);
  protected readonly state = new ActionState();
  protected readonly mayManage = inject(AuthService).hasPermission(REQUEST_PURCHASES);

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
          void this.state.run(async () =>
            this.requisitions.set(await this.api.requisitions(query)),
          ),
      );
    });
  }

  protected open(requisition: RequisitionListItem): void {
    void this.router.navigate([REQUISITIONS_URL, requisition.id]);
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
      return `No requisitions match “${this.search()}”.`;
    }
    if (this.status()) {
      return 'No requisitions match these filters.';
    }
    return this.mayManage
      ? 'There are no requisitions yet. Create the first one with New requisition.'
      : 'There are no requisitions yet.';
  }
}
