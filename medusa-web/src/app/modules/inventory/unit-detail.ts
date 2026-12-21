import { DatePipe } from '@angular/common';
import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { ActionState } from '../../core/ui/action-state';
import { PageHeader } from '../../core/ui/page-header';
import { InventoryApi, MANAGE_CATALOG, Unit, UNITS_URL } from './inventory-api';

@Component({
  imports: [DatePipe, MatButtonModule, PageHeader, RouterLink],
  selector: 'app-unit-detail',
  templateUrl: './unit-detail.html',
})
export class UnitDetail {
  private readonly api = inject(InventoryApi);

  /** From the address. */
  readonly id = input.required<string>();

  protected readonly url = UNITS_URL;
  protected readonly crumbs = [{ label: 'Units of measure', url: UNITS_URL }];
  protected readonly userId = inject(AuthService).user()?.id;
  protected readonly mayManage = inject(AuthService).hasPermission(MANAGE_CATALOG);
  protected readonly unit = signal<Unit | undefined>(undefined);
  protected readonly state = new ActionState();

  constructor() {
    effect(() => {
      const id = this.id();
      untracked(() => void this.load(id));
    });
  }

  private async load(id: string): Promise<void> {
    this.unit.set(undefined);
    await this.state.run(async () => this.unit.set(await this.api.unit(id)));
  }
}
