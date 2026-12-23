import { Component, computed, inject, input, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatTableModule } from '@angular/material/table';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { Permissions } from '../../core/auth/permissions';
import { ActionState } from '../../core/ui/action-state';
import { Icon } from '../../core/ui/icon';
import { listParams, toText } from '../../core/ui/list-query';
import { PageHeader } from '../../core/ui/page-header';
import { SearchBox } from '../../core/ui/search-box';
import { RoleApi, ROLES_URL, RoleSummary } from './role-api';

/** The organization's roles and the built-in ones. The search is in the address. */
@Component({
  imports: [Icon, MatButtonModule, MatTableModule, PageHeader, RouterLink, SearchBox],
  selector: 'app-roles',
  styles: `
    .code {
      color: var(--mds-muted);
      font-family: ui-monospace, monospace;
      font-size: 0.8125rem;
    }
    @media (max-width: 600px) {
      .mat-column-code,
      .mat-column-permissions {
        display: none;
      }
    }
  `,
  templateUrl: './roles.html',
})
export class Roles {
  private readonly api = inject(RoleApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  /** From the address. */
  readonly search = input('', { transform: toText });

  protected readonly url = ROLES_URL;
  protected readonly columns = ['name', 'code', 'permissions', 'holders', 'kind'];
  protected readonly roles = signal<readonly RoleSummary[] | undefined>(undefined);
  protected readonly state = new ActionState();
  protected readonly mayManage = inject(AuthService).hasPermission(Permissions.roleManage);
  protected readonly shown = computed(() => {
    const text = this.search().toLowerCase();
    return (this.roles() ?? []).filter(
      (role) => !text || `${role.name} ${role.code}`.toLowerCase().includes(text),
    );
  });

  constructor() {
    void this.state.run(async () => this.roles.set(await this.api.list()));
  }

  protected open(role: RoleSummary): void {
    void this.router.navigate([ROLES_URL, role.id]);
  }

  protected show(change: Record<string, string>): void {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: listParams(change),
      queryParamsHandling: 'merge',
    });
  }
}
