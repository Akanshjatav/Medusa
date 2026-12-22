import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatTableModule } from '@angular/material/table';
import { Router, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { ActionState } from '../../core/ui/action-state';
import { ConfirmDialog, ConfirmDialogData } from '../../core/ui/confirm-dialog';
import { PageHeader } from '../../core/ui/page-header';
import {
  ORDERS_URL,
  ProcurementApi,
  PRODUCT_URL,
  Receipt,
  RECEIPTS_URL,
  RECEIVE_GOODS,
  STOCK_DOCUMENT_URL,
} from './procurement-api';
import { ProcurementStatus } from './procurement-status';

/** A goods receipt. A draft can be changed, posted or cancelled; a posted one links its stock. */
@Component({
  imports: [
    DatePipe,
    DecimalPipe,
    MatButtonModule,
    MatTableModule,
    PageHeader,
    ProcurementStatus,
    RouterLink,
  ],
  selector: 'app-receipt-detail',
  styles: `
    .section-title {
      margin: 0;
      font-size: 1rem;
    }
    .amount {
      text-align: end;
    }
  `,
  templateUrl: './receipt-detail.html',
})
export class ReceiptDetail {
  private readonly api = inject(ProcurementApi);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);

  /** From the address. */
  readonly id = input.required<string>();

  protected readonly url = RECEIPTS_URL;
  protected readonly ordersUrl = ORDERS_URL;
  protected readonly productUrl = PRODUCT_URL;
  protected readonly stockDocumentUrl = STOCK_DOCUMENT_URL;
  protected readonly crumbs = [{ label: 'Goods receipts', url: RECEIPTS_URL }];
  protected readonly userId = inject(AuthService).user()?.id;
  protected readonly mayReceive = inject(AuthService).hasPermission(RECEIVE_GOODS);
  protected readonly receipt = signal<Receipt | undefined>(undefined);
  protected readonly columns = ['line', 'orderLine', 'product', 'quantity', 'unit', 'received'];
  protected readonly state = new ActionState();
  /** Why posting from the form failed, shown until the next action. */
  protected readonly carried = signal<string>(
    (this.router.currentNavigation()?.extras.state?.['error'] as string | undefined) ?? '',
  );

  constructor() {
    effect(() => {
      const id = this.id();
      untracked(() => void this.load(id));
    });
  }

  protected who(id: string | null): string {
    return id === this.userId ? 'you' : 'another user';
  }

  protected async post(receipt: Receipt): Promise<void> {
    const what = receipt.lines
      .map((line) => `${+line.quantity} ${line.unit.code} of ${line.product.code}`)
      .join(', ');
    const data: ConfirmDialogData = {
      title: `Post ${receipt.number}?`,
      message: `This adds ${what} to ${receipt.warehouse.code} and cannot be changed afterwards.`,
      action: 'Post',
    };
    if (await this.confirm(data)) {
      await this.change(receipt, 'post');
    }
  }

  protected async cancel(receipt: Receipt): Promise<void> {
    const data: ConfirmDialogData = {
      title: `Cancel ${receipt.number}?`,
      message: 'The draft stays in the list as cancelled. No stock was added by it.',
      action: `Cancel ${receipt.number}`,
    };
    if (await this.confirm(data)) {
      await this.change(receipt, 'cancel');
    }
  }

  private async change(receipt: Receipt, action: 'post' | 'cancel'): Promise<void> {
    this.carried.set('');
    await this.state.run(async () =>
      this.receipt.set(await this.api.changeReceipt(receipt.id, action)),
    );
  }

  private async confirm(data: ConfirmDialogData): Promise<boolean> {
    const dialog = this.dialog.open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, {
      data,
    });
    return (await firstValueFrom(dialog.afterClosed())) === true;
  }

  private async load(id: string): Promise<void> {
    this.receipt.set(undefined);
    await this.state.run(async () => this.receipt.set(await this.api.receipt(id)));
  }
}
