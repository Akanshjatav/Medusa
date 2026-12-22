import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialog } from '@angular/material/dialog';
import { MatTableModule } from '@angular/material/table';
import { firstValueFrom } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { Permissions } from '../../core/auth/permissions';
import { ActionState } from '../../core/ui/action-state';
import { ConfirmDialog, ConfirmDialogData } from '../../core/ui/confirm-dialog';
import { Icon } from '../../core/ui/icon';
import { PageHeader } from '../../core/ui/page-header';
import {
  TransferAction,
  TransferApi,
  TransferItem,
  TransferKind,
  TransferPlan,
} from './transfer-api';

const KINDS: Record<TransferKind, string> = {
  SETTING: 'Setting',
  CUSTOM_FIELD: 'Custom field',
  SAVED_VIEW: 'Shared view',
  PACKAGE: 'Package',
};
const ACTIONS: Record<TransferAction, string> = {
  BLOCKED: 'Blocked',
  CREATE: 'New',
  UPDATE: 'Changed',
  UNCHANGED: 'Unchanged',
};
const ORDER: readonly TransferAction[] = ['BLOCKED', 'CREATE', 'UPDATE', 'UNCHANGED'];
export const TRANSFER_URL = '/admin/configuration-transfer';

/**
 * Exports this installation's configuration to a signed file, and imports one from another
 * installation: a preview first, then everything or nothing.
 */
@Component({
  imports: [DatePipe, Icon, MatButtonModule, MatCheckboxModule, MatTableModule, PageHeader],
  selector: 'app-configuration-transfer',
  styles: `
    .intro {
      margin: 0 0 0.5rem;
      color: var(--mds-muted);
    }
    .actions {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 0.75rem;
      margin-top: 0.75rem;
    }
    .summary {
      display: flex;
      flex-wrap: wrap;
      gap: 0.25rem 1rem;
      margin: 1rem 0 0.5rem;
    }
    .result {
      font-weight: 600;
    }
    .BLOCKED {
      color: var(--mat-sys-error);
    }
    .CREATE {
      color: var(--mds-accent-text);
    }
    .UPDATE {
      color: var(--mds-warning-text);
    }
    .UNCHANGED {
      color: var(--mds-muted);
    }
    input[type='file'] {
      display: none;
    }
    .done {
      color: var(--mds-accent-text);
      font-weight: 600;
    }
  `,
  templateUrl: './configuration-transfer.html',
})
export class ConfigurationTransfer {
  private readonly api = inject(TransferApi);
  private readonly dialog = inject(MatDialog);
  private readonly auth = inject(AuthService);

  protected readonly mayExport = this.auth.hasPermission(Permissions.configurationExport);
  protected readonly mayImport = this.auth.hasPermission(Permissions.configurationImport);
  protected readonly exporting = new ActionState();
  protected readonly importing = new ActionState();
  protected readonly fileName = signal('');
  private readonly file = signal('');
  protected readonly plan = signal<TransferPlan | undefined>(undefined);
  protected readonly hideUnchanged = signal(true);
  protected readonly kinds = KINDS;
  protected readonly actions = ACTIONS;
  protected readonly columns = ['kind', 'name', 'action', 'detail'];

  protected readonly counts = computed(() => {
    const items = this.plan()?.items ?? [];
    return ORDER.map((action) => ({
      action,
      count: items.filter((item) => item.action === action).length,
    })).filter((entry) => entry.count);
  });
  /** Blocked first, then new, changed and unchanged; the server's order within each. */
  protected readonly rows = computed<readonly TransferItem[]>(() =>
    [...(this.plan()?.items ?? [])]
      .filter((item) => !this.hideUnchanged() || item.action !== 'UNCHANGED')
      .sort((a, b) => ORDER.indexOf(a.action) - ORDER.indexOf(b.action)),
  );
  protected readonly changes = computed(
    () =>
      this.plan()?.items.filter((item) => item.action === 'CREATE' || item.action === 'UPDATE')
        .length ?? 0,
  );

  protected kindLabel(item: TransferItem): string {
    return KINDS[item.kind];
  }

  protected actionLabel(item: TransferItem): string {
    return ACTIONS[item.action];
  }

  protected async export(): Promise<void> {
    await this.exporting.run(async () => {
      const file = await this.api.export();
      const link = document.createElement('a');
      link.href = URL.createObjectURL(new Blob([file.content], { type: 'application/json' }));
      link.download = file.name;
      link.click();
      URL.revokeObjectURL(link.href);
    });
  }

  protected async choose(input: HTMLInputElement): Promise<void> {
    const chosen = input.files?.[0];
    input.value = '';
    if (!chosen) {
      return;
    }
    this.plan.set(undefined);
    this.fileName.set(chosen.name);
    await this.importing.run(async () => {
      const text = await chosen.text();
      this.file.set(text);
      this.plan.set(await this.api.preview(text));
    });
  }

  protected async apply(): Promise<void> {
    const plan = this.plan();
    if (!plan?.applicable || plan.applied) {
      return;
    }
    const data: ConfirmDialogData = {
      title: `Apply ${this.changes()} ${this.changes() === 1 ? 'change' : 'changes'}?`,
      message: `Settings, custom fields and shared views from ${plan.sourceInstance} are applied here, all together. Custom field changes become new published versions, which you can roll back.`,
      action: 'Apply',
    };
    const dialog = this.dialog.open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, {
      data,
    });
    if (!(await firstValueFrom(dialog.afterClosed()))) {
      return;
    }
    await this.importing.run(async () => this.plan.set(await this.api.import(this.file())));
  }
}
