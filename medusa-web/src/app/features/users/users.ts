import { DatePipe } from '@angular/common';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatSortModule, Sort } from '@angular/material/sort';
import { MatTableModule } from '@angular/material/table';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { Permissions } from '../../core/auth/permissions';
import { ActionState } from '../../core/ui/action-state';
import { Icon } from '../../core/ui/icon';
import { listParams, toDirection, toPage, toSort, toText } from '../../core/ui/list-query';
import { PageHeader } from '../../core/ui/page-header';
import { SearchBox } from '../../core/ui/search-box';
import { User, USER_SORTS, UserApi, UserPage } from './user-api';

/** Lists the users of the logged-in user's organization. A row opens the user. */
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
  selector: 'app-users',
  templateUrl: './users.html',
})
export class Users {
  private readonly api = inject(UserApi);
  private readonly auth = inject(AuthService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  // From the address.
  readonly page = input(0, { transform: toPage });
  readonly size = input(20, {
    transform: (value: unknown) => [20, 50, 100].find((size) => size === Number(value)) ?? 20,
  });
  readonly search = input('', { transform: toText });
  readonly sort = input(undefined, { transform: toSort(USER_SORTS) });
  readonly direction = input(undefined, { transform: toDirection });

  protected readonly sortColumn = computed(() => this.sort() ?? 'username');
  protected readonly sortDirection = computed(() => this.direction() ?? 'asc');
  protected readonly columns = ['username', 'email', 'roles', 'active', 'createdAt'];
  protected readonly users = signal<UserPage | undefined>(undefined);
  protected readonly state = new ActionState();
  protected readonly selfId = this.auth.user()?.id;
  protected readonly mayCreate = this.auth.hasPermission(Permissions.userCreate);

  constructor() {
    effect(() => {
      const query = {
        page: this.page(),
        size: this.size(),
        search: this.search(),
        sort: this.sortColumn(),
        direction: this.sortDirection(),
      };
      untracked(() => void this.state.run(async () => this.users.set(await this.api.list(query))));
    });
  }

  protected open(user: User): void {
    void this.router.navigate(['/admin/users', user.id]);
  }

  protected sorted({ active, direction }: Sort): void {
    this.show({ sort: active, direction: direction || 'asc' });
  }

  /** Any change other than turning the page starts again on the first page. */
  protected show(change: Record<string, string | number>): void {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: listParams(change),
      queryParamsHandling: 'merge',
    });
  }
}
