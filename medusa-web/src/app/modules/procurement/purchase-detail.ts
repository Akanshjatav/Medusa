import { CurrencyPipe, DatePipe, DecimalPipe } from '@angular/common';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatTableModule } from '@angular/material/table';
import { Router, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { ActionState } from '../../core/ui/action-state';
import { ConfirmDialog, ConfirmDialogData } from '../../core/ui/confirm-dialog';
import { RecordPanels } from '../../core/modules/record-panels';
import { PageHeader } from '../../core/ui/page-header';
import { ChooseSupplierData, ChooseSupplierDialog } from './choose-supplier-dialog';
import { DecisionDialog, DecisionDialogData } from './decision-dialog';
import {
  APPROVE_PURCHASES,
  MANAGE_ORDERS,
  Order,
  OrderAction,
  ORDERS_URL,
  ProcurementApi,
  PRODUCT_URL,
  RECEIPTS_URL,
  ReceiptListItem,
  RECEIVE_GOODS,
  REQUEST_PURCHASES,
  Requisition,
  REQUISITIONS_URL,
  SUPPLIER_URL,
} from './procurement-api';
import { ProcurementStatus } from './procurement-status';
import { PurchaseKind } from './purchase-form';

interface Button {
  readonly action: OrderAction | 'edit' | 'make-order' | 'receive';
  readonly label: string;
  readonly filled?: boolean;
}

type Shown = { kind: 'requisition'; record: Requisition } | { kind: 'order'; record: Order };

/**
 * A requisition or purchase order, with the buttons its status and the user's permissions allow.
 * The backend decides; the buttons only leave out what would certainly be refused.
 */
@Component({
  imports: [
    CurrencyPipe,
    DatePipe,
    DecimalPipe,
    MatButtonModule,
    MatTableModule,
    PageHeader,
    RecordPanels,
    ProcurementStatus,
    RouterLink,
  ],
  selector: 'app-purchase-detail',
  styles: `
    .section-title {
      margin: 0;
      font-size: 1rem;
    }
    .amount {
      text-align: end;
    }
    .bar {
      display: inline-block;
      width: 4.5rem;
      height: 0.375rem;
      margin-left: 0.5rem;
      overflow: hidden;
      border-radius: 999px;
      background: var(--mds-line);
      vertical-align: middle;
    }
    .bar span {
      display: block;
      height: 100%;
      background: var(--mds-accent);
    }
  `,
  templateUrl: './purchase-detail.html',
})
export class PurchaseDetail {
  private readonly api = inject(ProcurementApi);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  private readonly auth = inject(AuthService);

  /** From the route. */
  readonly kind = input.required<PurchaseKind>();
  /** From the address. */
  readonly id = input.required<string>();

  protected readonly productUrl = PRODUCT_URL;
  protected readonly supplierUrl = SUPPLIER_URL;
  protected readonly ordersUrl = ORDERS_URL;
  protected readonly requisitionsUrl = REQUISITIONS_URL;
  protected readonly receiptsUrl = RECEIPTS_URL;
  protected readonly userId = this.auth.user()?.id;
  protected readonly shown = signal<Shown | undefined>(undefined);
  protected readonly receipts = signal<readonly ReceiptListItem[]>([]);
  protected readonly order = computed(() => {
    const shown = this.shown();
    return shown?.kind === 'order' ? shown.record : undefined;
  });
  protected readonly requisition = computed(() => {
    const shown = this.shown();
    return shown?.kind === 'requisition' ? shown.record : undefined;
  });
  protected readonly state = new ActionState();
  protected readonly crumbs = computed(() =>
    this.kind() === 'order'
      ? [{ label: 'Purchase orders', url: ORDERS_URL }]
      : [{ label: 'Purchase requisitions', url: REQUISITIONS_URL }],
  );
  protected readonly lineColumns = computed(() =>
    this.kind() === 'order'
      ? ['line', 'product', 'quantity', 'unit', 'price', 'lineTotal', 'received', 'note']
      : ['line', 'product', 'quantity', 'unit', 'note'],
  );
  protected readonly receiptColumns = ['number', 'deliveryNote', 'postingDate', 'status'];
  protected readonly buttons = computed(() => {
    const shown = this.shown();
    return shown ? this.buttonsFor(shown) : [];
  });

  constructor() {
    effect(() => {
      const kind = this.kind();
      const id = this.id();
      untracked(() => void this.load(kind, id));
    });
  }

  /** "you" or "another user", until user names can be shown. */
  protected who(id: string | null): string {
    return id === this.userId ? 'you' : 'another user';
  }

  protected pricesMissing(order: Order): boolean {
    return order.total === null || order.lines.some((line) => line.unitPrice === null);
  }

  protected receivedShare(line: { quantity: number; receivedQuantity: number }): number {
    return Math.min(100, (100 * line.receivedQuantity) / line.quantity);
  }

  protected async press(button: Button): Promise<void> {
    const shown = this.shown()!;
    const record = shown.record;
    const base = shown.kind === 'order' ? ORDERS_URL : REQUISITIONS_URL;
    switch (button.action) {
      case 'edit':
        await this.router.navigate([base, record.id, 'edit']);
        return;
      case 'receive':
        await this.router.navigate([RECEIPTS_URL, 'new'], { queryParams: { order: record.id } });
        return;
      case 'make-order':
        return this.makeOrder(record as Requisition);
      case 'approve':
      case 'reject': {
        const note = await this.decide(record.number, button.action);
        if (note !== undefined) {
          await this.change(button.action, note);
        }
        return;
      }
      case 'cancel':
      case 'close':
        if (await this.confirm(this.confirmation(record.number, button.action))) {
          await this.change(button.action);
        }
        return;
      default:
        await this.change(button.action);
    }
  }

  private buttonsFor({ kind, record }: Shown): readonly Button[] {
    const may = (permission: string) => this.auth.hasPermission(permission);
    const manage = may(kind === 'order' ? MANAGE_ORDERS : REQUEST_PURCHASES);
    const buttons: Button[] = [];
    const add = (allowed: boolean, button: Button) => allowed && buttons.push(button);
    switch (record.status) {
      case 'DRAFT':
        add(manage, { action: 'submit', label: 'Submit for approval', filled: true });
        add(manage, { action: 'edit', label: 'Edit' });
        add(manage, { action: 'cancel', label: 'Cancel' });
        break;
      case 'SUBMITTED':
        add(may(APPROVE_PURCHASES), { action: 'approve', label: 'Approve', filled: true });
        add(may(APPROVE_PURCHASES), { action: 'reject', label: 'Reject' });
        add(manage, { action: 'reopen', label: 'Back to draft' });
        add(manage, { action: 'cancel', label: 'Cancel' });
        break;
      case 'REJECTED':
        add(manage, { action: 'reopen', label: 'Back to draft', filled: true });
        add(manage, { action: 'cancel', label: 'Cancel' });
        break;
      case 'APPROVED':
        if (kind === 'order') {
          add(manage, { action: 'order', label: 'Mark as sent', filled: true });
        } else {
          add(may(MANAGE_ORDERS), {
            action: 'make-order',
            label: 'Make purchase order',
            filled: true,
          });
        }
        add(manage, { action: 'cancel', label: 'Cancel' });
        break;
      case 'ORDERED':
      case 'PARTLY_RECEIVED':
        if (kind === 'order') {
          add(may(RECEIVE_GOODS), { action: 'receive', label: 'Receive goods', filled: true });
          add(manage, { action: 'close', label: 'Close' });
          add(manage && record.status === 'ORDERED', { action: 'cancel', label: 'Cancel' });
        }
        break;
    }
    return buttons;
  }

  private confirmation(number: string, action: 'cancel' | 'close'): ConfirmDialogData {
    return action === 'close'
      ? {
          title: `Close ${number}?`,
          message:
            'Nothing more is expected from the supplier. Goods already received stay in stock, and no more can be received for this order.',
          action: 'Close order',
        }
      : {
          title: `Cancel ${number}?`,
          message: 'It stays in the list as cancelled and cannot be used again.',
          action: `Cancel ${number}`,
        };
  }

  private async decide(number: string, action: 'approve' | 'reject'): Promise<string | undefined> {
    const data: DecisionDialogData =
      action === 'approve'
        ? {
            title: `Approve ${number}?`,
            message: 'Someone other than its author or submitter must approve it.',
            action: 'Approve',
            noteRequired: false,
          }
        : {
            title: `Reject ${number}?`,
            message: 'Its author can change it and submit it again.',
            action: 'Reject',
            noteRequired: true,
          };
    const dialog = this.dialog.open<DecisionDialog, DecisionDialogData, string>(DecisionDialog, {
      data,
    });
    return firstValueFrom(dialog.afterClosed());
  }

  private async makeOrder(requisition: Requisition): Promise<void> {
    const data: ChooseSupplierData = { requisitionId: requisition.id, number: requisition.number };
    const dialog = this.dialog.open<ChooseSupplierDialog, ChooseSupplierData, Order>(
      ChooseSupplierDialog,
      { data },
    );
    const order = await firstValueFrom(dialog.afterClosed());
    if (order) {
      await this.router.navigate([ORDERS_URL, order.id]);
    }
  }

  private async change(action: OrderAction, note?: string): Promise<void> {
    const shown = this.shown()!;
    await this.state.run(async () => {
      if (shown.kind === 'order') {
        this.shown.set({
          kind: 'order',
          record: await this.api.changeOrder(shown.record.id, action, note),
        });
      } else {
        const record = await this.api.changeRequisition(
          shown.record.id,
          action as Exclude<OrderAction, 'order' | 'close'>,
          note,
        );
        this.shown.set({ kind: 'requisition', record });
      }
    });
  }

  private async confirm(data: ConfirmDialogData): Promise<boolean> {
    const dialog = this.dialog.open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, {
      data,
    });
    return (await firstValueFrom(dialog.afterClosed())) === true;
  }

  private async load(kind: PurchaseKind, id: string): Promise<void> {
    this.shown.set(undefined);
    this.receipts.set([]);
    await this.state.run(async () => {
      if (kind === 'order') {
        const [record, receipts] = await Promise.all([this.api.order(id), this.api.receiptsOf(id)]);
        this.receipts.set(receipts);
        this.shown.set({ kind, record });
      } else {
        this.shown.set({ kind, record: await this.api.requisition(id) });
      }
    });
  }
}
