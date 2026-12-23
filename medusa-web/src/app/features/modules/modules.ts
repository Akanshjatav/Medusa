import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatSortModule, Sort } from '@angular/material/sort';
import { MatTableModule } from '@angular/material/table';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { Permissions } from '../../core/auth/permissions';
import { NavigationService } from '../../core/modules/navigation.service';
import { ActionState } from '../../core/ui/action-state';
import { ConfirmDialog, ConfirmDialogData } from '../../core/ui/confirm-dialog';
import { PageHeader } from '../../core/ui/page-header';
import { SearchBox } from '../../core/ui/search-box';
import { ModuleApi, PlatformModule } from './module-api';

/** Lists the installed modules and turns them on and off for the whole instance. */
@Component({
  imports: [MatButtonModule, MatSortModule, MatTableModule, PageHeader, RouterLink, SearchBox],
  selector: 'app-modules',
  templateUrl: './modules.html',
})
export class Modules implements OnInit {
  private readonly api = inject(ModuleApi);
  private readonly auth = inject(AuthService);
  private readonly dialog = inject(MatDialog);
  private readonly navigation = inject(NavigationService);

  protected readonly columns = ['name', 'version', 'status', 'dependencies', 'neededBy', 'action'];
  protected readonly modules = signal<readonly PlatformModule[] | undefined>(undefined);
  protected readonly search = signal('');
  protected readonly sort = signal<Sort>({ active: 'name', direction: 'asc' });
  /** All modules fit on one page, so searching and sorting happen here. */
  protected readonly shown = computed(() => {
    const modules = this.modules();
    if (!modules) {
      return undefined;
    }
    const text = this.search().toLowerCase();
    const { active, direction } = this.sort();
    const key = (module: PlatformModule) =>
      active === 'status' ? this.status(module) : module.name.toLowerCase();
    return modules
      .filter((module) => `${module.name} ${module.description}`.toLowerCase().includes(text))
      .sort((a, b) => key(a).localeCompare(key(b)) * (direction === 'desc' ? -1 : 1));
  });
  protected readonly state = new ActionState();
  protected readonly mayActivate = this.auth.hasPermission(Permissions.moduleActivate);
  protected readonly mayDeactivate = this.auth.hasPermission(Permissions.moduleDeactivate);
  protected readonly mayReadSettings = this.auth.hasPermission(Permissions.configurationRead);

  ngOnInit(): void {
    void this.state.run(() => this.reload());
  }

  protected status(module: PlatformModule): string {
    if (module.registrationStatus === 'MISSING') {
      return 'Not installed';
    }
    return module.activationStatus === 'ACTIVE' ? 'On' : 'Off';
  }

  /** Names for module identifiers, in the order given. */
  protected names(ids: readonly string[]): string {
    const all = this.modules() ?? [];
    return ids.map((id) => all.find((module) => module.id === id)?.name ?? id).join(', ');
  }

  /** The modules that are on and need this one; it cannot be turned off while there are any. */
  protected activeDependents(module: PlatformModule): string {
    const all = this.modules() ?? [];
    return this.names(
      module.neededBy.filter(
        (id) => all.find((other) => other.id === id)?.activationStatus === 'ACTIVE',
      ),
    );
  }

  protected activate(module: PlatformModule): Promise<void> {
    return this.change(module, 'activate');
  }

  protected async deactivate(module: PlatformModule): Promise<void> {
    const data: ConfirmDialogData = {
      title: `Turn off ${module.name}?`,
      message: 'Nobody will be able to use it until it is turned on again. Its data is kept.',
      action: 'Turn off',
    };
    const dialog = this.dialog.open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, {
      data,
    });
    if (await firstValueFrom(dialog.afterClosed())) {
      await this.change(module, 'deactivate');
    }
  }

  private async change(
    module: PlatformModule,
    operation: 'activate' | 'deactivate',
  ): Promise<void> {
    await this.state.run(async () => {
      await this.api.change(module.id, operation);
      await Promise.all([this.reload(), this.navigation.refresh()]);
    });
  }

  private async reload(): Promise<void> {
    this.modules.set(await this.api.list());
  }
}
