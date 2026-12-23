import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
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
  Movement,
  MovementKind,
  ORDERS_URL,
  PRODUCT_URL,
  SalesOrderApi,
  STOCK_DOCUMENT_URL,
} from './order-api';
import { MOVEMENT_TEXTS } from './movement-texts';
import { SalesStatus } from './sales-status';

/** A dispatch or a customer return. A draft can be changed, posted or cancelled. */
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
  selector: 'app-sales-movement-detail',
  styles: `
    .section-title {
      margin: 0;
      font-size: 1rem;
    }
    .amount {
      text-align: end;
    }
  `,
  templateUrl: './movement-detail.html',
})
export class SalesMovementDetail {
  private readonly api = inject(SalesOrderApi);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  private readonly auth = inject(AuthService);

  /** From the route and the address. */
  readonly kind = input.required<MovementKind>();
  readonly id = input.required<string>();

  protected readonly texts = computed(() => MOVEMENT_TEXTS[this.kind()]);
  protected readonly crumbs = computed(() => [{ label: this.texts().many, url: this.texts().url }]);
  protected readonly ordersUrl = ORDERS_URL;
  protected readonly productUrl = PRODUCT_URL;
  protected readonly stockDocumentUrl = STOCK_DOCUMENT_URL;
  protected readonly userId = this.auth.user()?.id;
  protected readonly mayChange = computed(() => this.auth.hasPermission(this.texts().permission));
  protected readonly item = signal<Movement | undefined>(undefined);
  protected readonly columns = computed(() => [
    'line',
    'orderLine',
    'product',
    'quantity',
    this.kind() === 'dispatch' ? 'progress' : 'returned',
  ]);
  protected readonly state = new ActionState();
  /** Why posting from the form failed, shown until the next action. */
  protected readonly carried = signal<string>(
    (this.router.currentNavigation()?.extras.state?.['error'] as string | undefined) ?? '',
  );

  constructor() {
    effect(() => {
      const kind = this.kind();
      const id = this.id();
      untracked(() => void this.load(kind, id));
    });
  }

  protected who(id: string | null): string {
    return id === this.userId ? 'you' : 'another user';
  }

  protected addressText(item: Movement): string {
    const address = item.address;
    if (!address) {
      return 'None';
    }
    return [address.label, address.line1, address.line2, address.city, address.country]
      .filter(Boolean)
      .join(', ');
  }

  protected async post(item: Movement): Promise<void> {
    const what = item.lines
      .map((line) => `${+line.quantity} ${line.baseUnit?.code ?? ''} of ${line.product.code}`)
      .join(', ');
    const data: ConfirmDialogData = {
      title: `Post ${item.number}?`,
      message: `This ${this.texts().effect(what, item.warehouse.code ?? 'the warehouse')} and cannot be changed afterwards.`,
      action: 'Post',
    };
    if (await this.confirm(data)) {
      await this.change(item, 'post');
    }
  }

  protected async cancel(item: Movement): Promise<void> {
    const data: ConfirmDialogData = {
      title: `Cancel ${item.number}?`,
      message: 'The draft stays in the list as cancelled. It changed no stock.',
      action: `Cancel ${item.number}`,
    };
    if (await this.confirm(data)) {
      await this.change(item, 'cancel');
    }
  }

  private async change(item: Movement, action: 'post' | 'cancel'): Promise<void> {
    this.carried.set('');
    await this.state.run(async () =>
      this.item.set(await this.api.changeMovement(this.kind(), item.id, action)),
    );
  }

  private async confirm(data: ConfirmDialogData): Promise<boolean> {
    const dialog = this.dialog.open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, {
      data,
    });
    return (await firstValueFrom(dialog.afterClosed())) === true;
  }

  private async load(kind: MovementKind, id: string): Promise<void> {
    this.item.set(undefined);
    await this.state.run(async () => this.item.set(await this.api.movement(kind, id)));
  }
}
