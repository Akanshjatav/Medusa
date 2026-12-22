import { DecimalPipe } from '@angular/common';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { Router, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { ActionState } from '../../core/ui/action-state';
import { ConfirmDialog, ConfirmDialogData } from '../../core/ui/confirm-dialog';
import { PageHeader } from '../../core/ui/page-header';
import {
  Order,
  OrderLine,
  ORDERS_URL,
  ProcurementApi,
  Receipt,
  RECEIPTS_URL,
  RECEIVE_GOODS,
} from './procurement-api';

/** Above zero, up to 15 digits and 4 decimals; empty means nothing of this line arrived. */
const QUANTITY = /^\s*((?!0*(\.0*)?\s*$)\d{1,15}(\.\d{1,4})?)?\s*$/;

interface Row {
  readonly line: OrderLine;
  readonly open: number;
  readonly quantity: FormControl<string>;
}

/**
 * Records what arrived of a purchase order: a new draft receipt (`?order=`), or a draft's changes.
 * Saving and posting are two calls; if posting fails, the draft is kept and can be posted later.
 */
@Component({
  imports: [
    DecimalPipe,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    PageHeader,
    ReactiveFormsModule,
    RouterLink,
  ],
  selector: 'app-receipt-form',
  styles: `
    .form-page {
      max-width: 64rem;
    }
    .pair {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(14rem, 1fr));
      gap: 0 1rem;
    }
    table {
      width: 100%;
      border-collapse: collapse;
    }
    th,
    td {
      padding: 0.375rem 0.5rem;
      border-bottom: 1px solid var(--mds-line);
      text-align: start;
      vertical-align: middle;
    }
    th {
      color: var(--mds-muted);
      font-size: 0.8125rem;
      font-weight: 500;
    }
    .amount {
      text-align: end;
    }
    td mat-form-field {
      width: 9rem;
    }
  `,
  templateUrl: './receipt-form.html',
})
export class ReceiptForm {
  private readonly api = inject(ProcurementApi);
  private readonly router = inject(Router);
  private readonly dialog = inject(MatDialog);

  /** From the address: the order for a new receipt, or the draft receipt to change. */
  readonly order = input<string>();
  readonly id = input<string>();

  protected readonly allowed = inject(AuthService).hasPermission(RECEIVE_GOODS);
  protected readonly ordersUrl = ORDERS_URL;
  protected readonly receiptsUrl = RECEIPTS_URL;
  protected readonly purchaseOrder = signal<Order | undefined>(undefined);
  protected readonly editing = signal<Receipt | undefined>(undefined);
  protected readonly rows = signal<readonly Row[]>([]);
  protected readonly state = new ActionState();
  protected readonly deliveryNote = new FormControl('', {
    nonNullable: true,
    validators: [Validators.maxLength(100)],
  });
  protected readonly note = new FormControl('', {
    nonNullable: true,
    validators: [Validators.maxLength(2000)],
  });
  protected readonly nothing = signal(false);
  protected readonly title = computed(() => {
    const receipt = this.editing();
    const order = this.purchaseOrder();
    return receipt
      ? `Edit ${receipt.number}`
      : `Receive goods${order ? ' for ' + order.number : ''}`;
  });
  protected readonly crumbs = computed(() => {
    const order = this.purchaseOrder();
    return order
      ? [
          { label: 'Purchase orders', url: ORDERS_URL },
          { label: order.number, url: `${ORDERS_URL}/${order.id}` },
        ]
      : [{ label: 'Goods receipts', url: RECEIPTS_URL }];
  });

  constructor() {
    effect(() => {
      const orderId = this.order();
      const id = this.id();
      untracked(() => void this.load(orderId, id));
    });
  }

  protected async save(post: boolean): Promise<void> {
    const controls = [this.deliveryNote, this.note, ...this.rows().map((row) => row.quantity)];
    controls.forEach((control) => control.markAsTouched());
    const lines = this.rows()
      .filter((row) => row.quantity.value.trim())
      .map((row) => ({ row, orderLine: row.line.lineNumber, quantity: row.quantity.value.trim() }));
    this.nothing.set(!lines.length);
    if (controls.some((control) => control.invalid) || !lines.length || this.state.busy()) {
      return;
    }
    const order = this.purchaseOrder()!;
    if (post && !(await this.confirm(this.confirmation(order, lines)))) {
      return;
    }
    const changes = {
      deliveryNote: this.deliveryNote.value,
      note: this.note.value,
      lines: lines.map(({ orderLine, quantity }) => ({ orderLine, quantity })),
    };
    const existing = this.editing();
    let saved: Receipt | undefined;
    const done = await this.state.run(async () => {
      saved = existing
        ? await this.api.updateReceipt(existing.id, changes)
        : await this.api.createReceipt(order.id, changes);
      if (post) {
        saved = await this.api.changeReceipt(saved.id, 'post');
      }
    });
    if (saved && (done || saved.status === 'DRAFT')) {
      // A refused post leaves the saved draft; its page shows why and can post it again.
      await this.router.navigate([RECEIPTS_URL, saved.id], {
        state: done ? undefined : { error: this.state.error() },
      });
    }
  }

  private confirmation(
    order: Order,
    lines: readonly { row: Row; quantity: string }[],
  ): ConfirmDialogData {
    const what = lines
      .map(({ row, quantity }) => `${+quantity} ${row.line.unit.code} of ${row.line.product.code}`)
      .join(', ');
    return {
      title: 'Post this receipt?',
      message: `This adds ${what} to ${order.warehouse.code} and cannot be changed afterwards.`,
      action: 'Post',
    };
  }

  private async confirm(data: ConfirmDialogData): Promise<boolean> {
    const dialog = this.dialog.open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, {
      data,
    });
    return (await firstValueFrom(dialog.afterClosed())) === true;
  }

  private async load(orderId: string | undefined, id: string | undefined): Promise<void> {
    this.purchaseOrder.set(undefined);
    this.editing.set(undefined);
    this.rows.set([]);
    await this.state.run(async () => {
      const receipt = id ? await this.api.receipt(id) : undefined;
      const wanted = receipt?.purchaseOrder.id ?? orderId;
      if (!wanted) {
        throw new Error('Open a purchase order and choose Receive goods.');
      }
      const order = await this.api.order(wanted);
      const draft = new Map(receipt?.lines.map((line) => [line.orderLine, line.quantity]));
      this.rows.set(
        order.lines.map((line) => ({
          line,
          open: Math.max(0, line.quantity - line.receivedQuantity),
          quantity: new FormControl(
            draft.has(line.lineNumber) ? String(draft.get(line.lineNumber)) : '',
            {
              nonNullable: true,
              validators: [Validators.pattern(QUANTITY)],
            },
          ),
        })),
      );
      if (receipt) {
        this.deliveryNote.setValue(receipt.deliveryNote ?? '');
        this.note.setValue(receipt.note ?? '');
        this.editing.set(receipt);
      }
      this.purchaseOrder.set(order);
    });
  }
}
