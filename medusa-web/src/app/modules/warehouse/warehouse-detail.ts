import { DatePipe } from '@angular/common';
import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { ActionState } from '../../core/ui/action-state';
import { ConfirmDialog, ConfirmDialogData } from '../../core/ui/confirm-dialog';
import { PageHeader } from '../../core/ui/page-header';
import { MANAGE_WAREHOUSES, Warehouse, WarehouseApi, WAREHOUSES_URL } from './warehouse-api';

@Component({
  imports: [DatePipe, MatButtonModule, PageHeader, RouterLink],
  selector: 'app-warehouse-detail',
  templateUrl: './warehouse-detail.html',
})
export class WarehouseDetail {
  private readonly api = inject(WarehouseApi);
  private readonly dialog = inject(MatDialog);

  /** From the address. */
  readonly id = input.required<string>();

  protected readonly url = WAREHOUSES_URL;
  protected readonly crumbs = [{ label: 'Warehouses', url: WAREHOUSES_URL }];
  protected readonly userId = inject(AuthService).user()?.id;
  protected readonly mayManage = inject(AuthService).hasPermission(MANAGE_WAREHOUSES);
  protected readonly warehouse = signal<Warehouse | undefined>(undefined);
  protected readonly state = new ActionState();

  constructor() {
    effect(() => {
      const id = this.id();
      untracked(() => void this.load(id));
    });
  }

  protected async deactivate(warehouse: Warehouse): Promise<void> {
    const data: ConfirmDialogData = {
      title: `Deactivate ${warehouse.code}?`,
      message:
        'It stays in the list and keeps its history, but it can no longer be chosen for new work until you activate it again.',
      action: 'Deactivate',
    };
    const dialog = this.dialog.open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, {
      data,
    });
    if (await firstValueFrom(dialog.afterClosed())) {
      await this.change(warehouse, 'deactivate');
    }
  }

  protected async change(
    warehouse: Warehouse,
    operation: 'activate' | 'deactivate',
  ): Promise<void> {
    await this.state.run(async () =>
      this.warehouse.set(await this.api.change(warehouse.id, operation)),
    );
  }

  private async load(id: string): Promise<void> {
    this.warehouse.set(undefined);
    await this.state.run(async () => this.warehouse.set(await this.api.get(id)));
  }
}
