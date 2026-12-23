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
import { Movement, MovementKind, Order, OrderLine, ORDERS_URL, SalesOrderApi } from './order-api';
import { MOVEMENT_TEXTS } from './movement-texts';

/** Above zero, up to 15 digits and 4 decimals; empty leaves the line out. */
const QUANTITY = /^\s*((?!0*(\.0*)?\s*$)\d{1,15}(\.\d{1,4})?)?\s*$/;

interface Row {
  readonly line: OrderLine;
  /** What may go now: reserved stock for a dispatch, dispatched and not returned for a return. */
  readonly open: number;
  readonly quantity: FormControl<string>;
}

/**
 * A new dispatch or return of a sales order (`?order=`), or a draft's changes. Quantities are in
 * each product's base unit. Saving and posting are two calls; if posting fails, the draft is kept.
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
  selector: 'app-sales-movement-form',
  styles: `
    .form-page {
      max-width: 64rem;
    }
    .pair {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(14rem, 1fr));
      gap: 1rem;
    }
    table {
      width: 100%;
      margin-top: 1rem;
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
  templateUrl: './movement-form.html',
})
export class SalesMovementForm {
  private readonly api = inject(SalesOrderApi);
  private readonly router = inject(Router);
  private readonly dialog = inject(MatDialog);
  private readonly auth = inject(AuthService);

  /** From the route, and from the address: the order for a new one, or the draft to change. */
  readonly kind = input.required<MovementKind>();
  readonly order = input<string>();
  readonly id = input<string>();

  protected readonly texts = computed(() => MOVEMENT_TEXTS[this.kind()]);
  protected readonly dispatching = computed(() => this.kind() === 'dispatch');
  protected readonly allowed = computed(() => this.auth.hasPermission(this.texts().permission));
  protected readonly ordersUrl = ORDERS_URL;
  protected readonly salesOrder = signal<Order | undefined>(undefined);
  protected readonly editing = signal<Movement | undefined>(undefined);
  protected readonly rows = signal<readonly Row[]>([]);
  protected readonly state = new ActionState();
  protected readonly reference = new FormControl('', {
    nonNullable: true,
    validators: [Validators.maxLength(100)],
  });
  protected readonly reason = new FormControl('', {
    nonNullable: true,
    validators: [Validators.maxLength(500)],
  });
  protected readonly note = new FormControl('', {
    nonNullable: true,
    validators: [Validators.maxLength(2000)],
  });
  protected readonly nothing = signal(false);
  protected readonly title = computed(() => {
    const existing = this.editing();
    const order = this.salesOrder();
    const what = this.dispatching() ? 'Dispatch goods' : 'Record a return';
    return existing ? `Edit ${existing.number}` : `${what}${order ? ' for ' + order.number : ''}`;
  });
  protected readonly crumbs = computed(() => {
    const order = this.salesOrder();
    return order
      ? [
          { label: 'Sales orders', url: ORDERS_URL },
          { label: order.number, url: `${ORDERS_URL}/${order.id}` },
        ]
      : [{ label: this.texts().many, url: this.texts().url }];
  });

  constructor() {
    effect(() => {
      const kind = this.kind();
      const orderId = this.order();
      const id = this.id();
      untracked(() => void this.load(kind, orderId, id));
    });
  }

  protected async save(post: boolean): Promise<void> {
    const kind = this.kind();
    if (!this.dispatching() && !this.reason.value.trim()) {
      this.reason.setErrors({ required: true });
    }
    const controls = [
      this.reference,
      this.reason,
      this.note,
      ...this.rows().map((row) => row.quantity),
    ];
    controls.forEach((control) => control.markAsTouched());
    const lines = this.rows()
      .filter((row) => row.quantity.value.trim())
      .map((row) => ({ row, orderLine: row.line.lineNumber, quantity: row.quantity.value.trim() }));
    this.nothing.set(!lines.length);
    if (controls.some((control) => control.invalid) || !lines.length || this.state.busy()) {
      return;
    }
    const order = this.salesOrder()!;
    if (post && !(await this.confirm(this.confirmation(order, lines)))) {
      return;
    }
    const changes = {
      ...(this.dispatching()
        ? { carrierReference: this.reference.value }
        : { reason: this.reason.value, customerReference: this.reference.value }),
      note: this.note.value,
      lines: lines.map(({ orderLine, quantity }) => ({ orderLine, quantity })),
    };
    const existing = this.editing();
    let saved: Movement | undefined;
    const done = await this.state.run(async () => {
      saved = existing
        ? await this.api.updateMovement(kind, existing.id, changes)
        : await this.api.createMovement(kind, order.id, changes);
      if (post) {
        saved = await this.api.changeMovement(kind, saved.id, 'post');
      }
    });
    if (saved && (done || saved.status === 'DRAFT')) {
      // A refused post leaves the saved draft; its page shows why and can post it again.
      await this.router.navigate([this.texts().url, saved.id], {
        state: done ? undefined : { error: this.state.error() },
      });
    }
  }

  private confirmation(
    order: Order,
    lines: readonly { row: Row; quantity: string }[],
  ): ConfirmDialogData {
    const what = lines
      .map(
        ({ row, quantity }) =>
          `${+quantity} ${row.line.baseUnit?.code ?? ''} of ${row.line.product.code}`,
      )
      .join(', ');
    return {
      title: `Post this ${this.texts().one}?`,
      message: `This ${this.texts().effect(what, order.warehouse.code ?? 'the warehouse')} and cannot be changed afterwards.`,
      action: 'Post',
    };
  }

  private async confirm(data: ConfirmDialogData): Promise<boolean> {
    const dialog = this.dialog.open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, {
      data,
    });
    return (await firstValueFrom(dialog.afterClosed())) === true;
  }

  private async load(
    kind: MovementKind,
    orderId: string | undefined,
    id: string | undefined,
  ): Promise<void> {
    this.salesOrder.set(undefined);
    this.editing.set(undefined);
    this.rows.set([]);
    await this.state.run(async () => {
      const existing = id ? await this.api.movement(kind, id) : undefined;
      const wanted = existing?.order.id ?? orderId;
      if (!wanted) {
        throw new Error('Open a sales order and start from there.');
      }
      const order = await this.api.order(wanted);
      const draft = new Map(existing?.lines.map((line) => [line.orderLine, line.quantity]));
      const dispatching = kind === 'dispatch';
      this.rows.set(
        order.lines
          .map((line) => ({
            line,
            open: dispatching ? line.reserved : Math.max(0, line.dispatched - line.returned),
          }))
          .filter(({ line, open }) => open > 0 || draft.has(line.lineNumber))
          .map(({ line, open }) => ({
            line,
            open,
            quantity: new FormControl(
              draft.has(line.lineNumber)
                ? String(draft.get(line.lineNumber))
                : dispatching && !existing
                  ? String(open)
                  : '',
              { nonNullable: true, validators: [Validators.pattern(QUANTITY)] },
            ),
          })),
      );
      if (existing) {
        this.reference.setValue(
          (dispatching ? existing.carrierReference : existing.customerReference) ?? '',
        );
        this.reason.setValue(existing.reason ?? '');
        this.note.setValue(existing.note ?? '');
        this.editing.set(existing);
      }
      this.salesOrder.set(order);
    });
  }
}
