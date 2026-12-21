import { DatePipe, DecimalPipe, formatNumber } from '@angular/common';
import { Component, inject, LOCALE_ID, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatTableModule } from '@angular/material/table';
import { Router, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { ActionState } from '../../core/ui/action-state';
import { PageHeader } from '../../core/ui/page-header';
import { ReasonDialog, ReasonDialogData } from './reason-dialog';
import {
  MOVEMENTS_URL,
  REPAIR_STOCK,
  StockApi,
  StockCheckReport,
  StockDiscrepancy,
} from './stock-api';

/** Finds stock totals that are not the sum of their movements. Checks when it opens. */
@Component({
  imports: [DatePipe, DecimalPipe, MatButtonModule, MatTableModule, PageHeader, RouterLink],
  selector: 'app-stock-check',
  styles: `
    .chip {
      white-space: normal;
    }
    .result {
      padding: 1.25rem;
    }
    .result p {
      margin: 0.5rem 0 0;
    }
  `,
  templateUrl: './stock-check.html',
})
export class StockCheck {
  private readonly api = inject(StockApi);
  private readonly dialog = inject(MatDialog);
  private readonly locale = inject(LOCALE_ID);
  private readonly router = inject(Router);

  protected readonly movementsUrl = MOVEMENTS_URL;
  protected readonly mayRepair = inject(AuthService).hasPermission(REPAIR_STOCK);
  protected readonly columns = [
    'product',
    'warehouse',
    'recorded',
    'expected',
    'difference',
    ...(this.mayRepair ? ['repair'] : []),
  ];
  protected readonly report = signal<StockCheckReport | undefined>(undefined);
  protected readonly state = new ActionState();

  constructor() {
    void this.check();
  }

  protected async check(): Promise<void> {
    await this.state.run(async () => this.report.set(await this.api.check()));
  }

  protected movementsOf(found: StockDiscrepancy) {
    return { product: found.product.id, warehouse: found.warehouse.id };
  }

  protected open(found: StockDiscrepancy): void {
    void this.router.navigate([MOVEMENTS_URL], { queryParams: this.movementsOf(found) });
  }

  protected async repair(found: StockDiscrepancy): Promise<void> {
    const amount = (value: number) =>
      `${formatNumber(value, this.locale, '1.0-4')} ${found.unit.code}`;
    const data: ReasonDialogData = {
      title: 'Repair this stock total?',
      message:
        `${found.product.code} in ${found.warehouse.code} changes from ${amount(found.recorded)} to ` +
        `${amount(found.expected)}, the sum of its movements. No stock moves. ` +
        'If the goods were miscounted, adjust the stock instead.',
      action: 'Repair',
      maxLength: 300,
    };
    const dialog = this.dialog.open<ReasonDialog, ReasonDialogData, string>(ReasonDialog, {
      data,
      width: '32rem',
    });
    const reason = await firstValueFrom(dialog.afterClosed());
    if (reason) {
      await this.state.run(async () => {
        await this.api.repair(found, reason);
        this.report.set(await this.api.check());
      });
    }
  }
}
