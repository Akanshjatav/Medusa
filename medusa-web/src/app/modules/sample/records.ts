import { DatePipe } from '@angular/common';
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
  CREATE_RECORDS,
  RECORD_SORTS,
  RecordApi,
  SampleRecord,
  SampleRecordPage,
} from './record-api';

/** Lists the records. Page, search and sorting are in the address, so going back returns to them. */
@Component({
  imports: [
    DatePipe,
    Icon,
    MatButtonModule,
    MatPaginatorModule,
    MatSortModule,
    MatTableModule,
    PageHeader,
    RouterLink,
    SearchBox,
  ],
  selector: 'app-sample-records',
  templateUrl: './records.html',
})
export class Records {
  private readonly api = inject(RecordApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  // From the address.
  readonly page = input(0, { transform: toPage });
  readonly search = input('', { transform: toText });
  readonly sort = input(undefined, { transform: toSort(RECORD_SORTS) });
  readonly direction = input(undefined, { transform: toDirection });

  /** Newest first unless the user chose otherwise. */
  protected readonly sortColumn = computed(() => this.sort() ?? 'createdAt');
  protected readonly sortDirection = computed(
    () => this.direction() ?? (this.sort() === 'name' ? 'asc' : 'desc'),
  );
  protected readonly columns = ['name', 'description', 'createdAt'];
  protected readonly records = signal<SampleRecordPage | undefined>(undefined);
  protected readonly state = new ActionState();
  protected readonly mayCreate = inject(AuthService).hasPermission(CREATE_RECORDS);

  constructor() {
    effect(() => {
      const query = {
        page: this.page(),
        search: this.search(),
        sort: this.sortColumn(),
        direction: this.sortDirection(),
      };
      untracked(
        () => void this.state.run(async () => this.records.set(await this.api.list(query))),
      );
    });
  }

  protected open(record: SampleRecord): void {
    void this.router.navigate(['/apps/sample/records', record.id]);
  }

  protected show(change: Record<string, string | number>): void {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: listParams(change),
      queryParamsHandling: 'merge',
    });
  }
}
