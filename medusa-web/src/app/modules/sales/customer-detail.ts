import { DatePipe } from '@angular/common';
import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatTableModule } from '@angular/material/table';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { ActionState } from '../../core/ui/action-state';
import { ConfirmDialog, ConfirmDialogData } from '../../core/ui/confirm-dialog';
import { PageHeader } from '../../core/ui/page-header';
import { addressLines, Customer, CUSTOMERS_URL, MANAGE_CUSTOMERS, SalesApi } from './sales-api';

/** A customer with its contacts and delivery addresses. */
@Component({
  imports: [DatePipe, MatButtonModule, MatTableModule, PageHeader, RouterLink],
  selector: 'app-customer-detail',
  styles: `
    .section-title {
      margin: 0;
      font-size: 1rem;
    }
    .addresses {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(15rem, 1fr));
      gap: 0.75rem;
      padding: 0 1rem 1rem;
    }
    .address {
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: 0.5rem;
      padding: 0.75rem;
    }
    .address h3 {
      display: flex;
      gap: 0.5rem;
      align-items: center;
      margin: 0 0 0.25rem;
      font-size: 0.95rem;
    }
    .address p {
      margin: 0;
    }
  `,
  templateUrl: './customer-detail.html',
})
export class CustomerDetail {
  private readonly api = inject(SalesApi);
  private readonly dialog = inject(MatDialog);

  /** From the address. */
  readonly id = input.required<string>();

  protected readonly url = CUSTOMERS_URL;
  protected readonly crumbs = [{ label: 'Customers', url: CUSTOMERS_URL }];
  protected readonly userId = inject(AuthService).user()?.id;
  protected readonly mayManage = inject(AuthService).hasPermission(MANAGE_CUSTOMERS);
  protected readonly customer = signal<Customer | undefined>(undefined);
  protected readonly contactColumns = ['name', 'role', 'email', 'phone'];
  protected readonly lines = addressLines;
  protected readonly state = new ActionState();

  constructor() {
    effect(() => {
      const id = this.id();
      untracked(() => void this.load(id));
    });
  }

  protected async deactivate(customer: Customer): Promise<void> {
    const data: ConfirmDialogData = {
      title: `Deactivate ${customer.code}?`,
      message:
        'It stays in the list and keeps its history, but it can no longer be chosen for new orders until you activate it again.',
      action: 'Deactivate',
    };
    const dialog = this.dialog.open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, {
      data,
    });
    if ((await firstValueFrom(dialog.afterClosed())) === true) {
      await this.change(customer, 'deactivate');
    }
  }

  protected async change(customer: Customer, operation: 'activate' | 'deactivate'): Promise<void> {
    await this.state.run(async () =>
      this.customer.set(await this.api.change(customer.id, operation)),
    );
  }

  private async load(id: string): Promise<void> {
    this.customer.set(undefined);
    await this.state.run(async () => this.customer.set(await this.api.customer(id)));
  }
}
