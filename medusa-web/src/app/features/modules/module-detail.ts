import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { Permissions } from '../../core/auth/permissions';
import { ActionState } from '../../core/ui/action-state';
import { PageHeader } from '../../core/ui/page-header';
import { ModuleApi, ModuleDetail as Detail } from './module-api';

/** One module: what it needs, what needs it and what roles can be allowed to do in it. */
@Component({
  imports: [MatButtonModule, PageHeader, RouterLink],
  selector: 'app-module-detail',
  templateUrl: './module-detail.html',
  styles: `
    table {
      width: 100%;
      border-collapse: collapse;
    }
    th,
    td {
      padding: 0.5rem 0.75rem 0.5rem 0;
      border-bottom: 1px solid var(--mds-line);
      text-align: left;
      vertical-align: top;
    }
    th {
      color: var(--mds-muted);
      font-weight: 500;
    }
    code {
      font-size: 0.8125rem;
    }
  `,
})
export class ModuleDetail {
  private readonly api = inject(ModuleApi);
  private readonly auth = inject(AuthService);

  /** From the address. */
  readonly moduleId = input.required<string>();

  protected readonly crumbs = [{ label: 'Modules', url: '/admin/modules' }];
  protected readonly detail = signal<Detail | undefined>(undefined);
  protected readonly state = new ActionState();
  protected readonly mayReadSettings = this.auth.hasPermission(Permissions.configurationRead);

  constructor() {
    effect(() => {
      const id = this.moduleId();
      untracked(() => void this.state.run(async () => this.detail.set(await this.api.get(id))));
    });
  }

  protected status(detail: Detail): string {
    if (detail.module.registrationStatus === 'MISSING') {
      return 'Not installed';
    }
    return detail.module.activationStatus === 'ACTIVE' ? 'On' : 'Off';
  }

  /** The names of the modules that are on and need this one, or an empty string. */
  protected activeDependents(detail: Detail): string {
    return detail.neededBy
      .filter((other) => other.active)
      .map((other) => other.name)
      .join(', ');
  }

  protected major(version: string): string {
    return version.split('.')[0];
  }

  protected needState(need: Detail['needs'][number]): string {
    if (!need.installed) {
      return 'Not installed';
    }
    if (!need.fits) {
      return `Version ${need.version} does not fit`;
    }
    return need.active ? 'On' : 'Off';
  }
}
