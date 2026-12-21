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
import { InventoryApi, MANAGE_CATALOG, Page, Unit, UNIT_SORTS, UNITS_URL } from './inventory-api';

/** Lists the units of measure. Page, search and sorting are in the address. */
@Component({
  imports: [
    Icon,
    MatButtonModule,
    MatPaginatorModule,
    MatSortModule,
    MatTableModule,
    PageHeader,
    RouterLink,
    SearchBox,
  ],
  selector: 'app-units',
  templateUrl: './units.html',
})
export class Units {
  private readonly api = inject(InventoryApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  // From the address.
  readonly page = input(0, { transform: toPage });
  readonly search = input('', { transform: toText });
  readonly sort = input(undefined, { transform: toSort(UNIT_SORTS) });
  readonly direction = input(undefined, { transform: toDirection });

  protected readonly url = UNITS_URL;
  protected readonly size = 20;
  protected readonly sortColumn = computed(() => this.sort() ?? 'code');
  protected readonly sortDirection = computed(() => this.direction() ?? 'asc');
  protected readonly columns = ['code', 'name', 'decimalPlaces'];
  protected readonly units = signal<Page<Unit> | undefined>(undefined);
  protected readonly state = new ActionState();
  protected readonly mayManage = inject(AuthService).hasPermission(MANAGE_CATALOG);

  constructor() {
    effect(() => {
      const query = {
        page: this.page(),
        size: this.size,
        search: this.search(),
        sort: this.sortColumn(),
        direction: this.sortDirection(),
      };
      untracked(() => void this.state.run(async () => this.units.set(await this.api.units(query))));
    });
  }

  protected open(unit: Unit): void {
    void this.router.navigate([UNITS_URL, unit.id]);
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
      return `No units match “${this.search()}”.`;
    }
    return this.mayManage
      ? 'There are no units yet. Create the first one with New unit, for example PCS for pieces.'
      : 'There are no units yet.';
  }
}
