import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatTableModule } from '@angular/material/table';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { errorMessage } from '../../core/api/api-error';
import { AuthService } from '../../core/auth/auth.service';
import { ActionState } from '../../core/ui/action-state';
import { ConfirmDialog, ConfirmDialogData } from '../../core/ui/confirm-dialog';
import { PageHeader } from '../../core/ui/page-header';
import {
  DISPATCH_GOODS,
  DISPATCHES_URL,
  MANAGE_ORDERS,
  Order,
  OrderAction,
  ORDERS_URL,
  PRODUCT_URL,
  RETURN_GOODS,
  RETURNS_URL,
  SalesOrderApi,
} from './order-api';
import { CUSTOMERS_URL } from './sales-api';
import { SalesStatus } from './sales-status';

/** A sales order with its lines, dispatches and returns, and the actions its status allows. */
@Component({
  imports: [
    DatePipe,
    DecimalPipe,
    MatButtonModule,
    MatTableModule,
    PageHeader,
    RouterLink,
    SalesStatus,
  ],
  selector: 'app-sales-order-detail',
  styles: `
    .section-title {
      margin: 0;
      font-size: 1rem;
    }
    .amount {
      text-align: end;
    }
    .short {
      color: var(--mds-warning-text);
      font-weight: 600;
    }
  `,
  templateUrl: './order-detail.html',
})
export class SalesOrderDetail {
  private readonly api = inject(SalesOrderApi);
  private readonly dialog = inject(MatDialog);
  private readonly auth = inject(AuthService);

  /** From the address. */
  readonly id = input.required<string>();

  protected readonly url = ORDERS_URL;
  protected readonly dispatchesUrl = DISPATCHES_URL;
  protected readonly returnsUrl = RETURNS_URL;
  protected readonly customersUrl = CUSTOMERS_URL;
  protected readonly productUrl = PRODUCT_URL;
  protected readonly crumbs = [{ label: 'Sales orders', url: ORDERS_URL }];
  protected readonly userId = this.auth.user()?.id;
  protected readonly mayManage = this.auth.hasPermission(MANAGE_ORDERS);
  protected readonly mayDispatch = this.auth.hasPermission(DISPATCH_GOODS);
  protected readonly mayReturn = this.auth.hasPermission(RETURN_GOODS);
  protected readonly order = signal<Order | undefined>(undefined);
  protected readonly state = new ActionState();
  protected readonly columns = [
    'line',
    'product',
    'ordered',
    'reserved',
    'shortfall',
    'dispatched',
    'returned',
  ];
  protected readonly holding = computed(() => {
    const status = this.order()?.status;
    return status === 'CONFIRMED' || status === 'PARTLY_DISPATCHED';
  });
  protected readonly anyReserved = computed(
    () => this.order()?.lines.some((line) => line.reserved > 0) ?? false,
  );
  protected readonly anyReturnable = computed(
    () => this.order()?.lines.some((line) => line.dispatched > line.returned) ?? false,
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

  protected addressText(order: Order): string[] {
    const address = order.address;
    if (!address) {
      return [];
    }
    const place = [address.postalCode ? `${address.city} ${address.postalCode}` : address.city];
    if (address.region) {
      place.push(address.region);
    }
    place.push(address.country);
    return [
      address.label,
      address.line1,
      ...(address.line2 ? [address.line2] : []),
      place.join(', '),
    ];
  }

  /** Reserves everything, or after asking, what is available when stock is short. */
  protected async confirm(order: Order): Promise<void> {
    let refusal = '';
    const done = await this.state.run(async () => {
      try {
        this.order.set(await this.api.changeOrder(order.id, 'confirm'));
      } catch (error) {
        if (error instanceof HttpErrorResponse && error.status === 409) {
          refusal = errorMessage(error);
          return;
        }
        throw error;
      }
    });
    if (!done || !refusal) {
      return;
    }
    const partly = await this.ask({
      title: `Not enough stock for ${order.number}`,
      message: `${refusal} Confirm anyway and reserve what is available? The rest can be reserved later with Reserve shortfall.`,
      action: 'Reserve what is available',
    });
    if (partly) {
      await this.state.run(async () =>
        this.order.set(await this.api.changeOrder(order.id, 'confirm', true)),
      );
    }
  }

  protected async change(order: Order, action: Exclude<OrderAction, 'confirm'>): Promise<void> {
    const questions: Record<typeof action, ConfirmDialogData | undefined> = {
      reserve: undefined,
      cancel: {
        title: `Cancel ${order.number}?`,
        message:
          order.status === 'DRAFT'
            ? 'The draft stays in the list as cancelled.'
            : 'Its reserved stock is given back and draft dispatches are cancelled.',
        action: `Cancel ${order.number}`,
      },
      close: {
        title: `Close ${order.number}?`,
        message:
          'Nothing more will be dispatched. Stock still reserved for it is given back and draft dispatches are cancelled. Goods can still be returned.',
        action: 'Close',
      },
    };
    const question = questions[action];
    if (question && !(await this.ask(question))) {
      return;
    }
    await this.state.run(async () => this.order.set(await this.api.changeOrder(order.id, action)));
  }

  private async ask(data: ConfirmDialogData): Promise<boolean> {
    const dialog = this.dialog.open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, {
      data,
    });
    return (await firstValueFrom(dialog.afterClosed())) === true;
  }

  private async load(id: string): Promise<void> {
    this.order.set(undefined);
    await this.state.run(async () => this.order.set(await this.api.order(id)));
  }
}
