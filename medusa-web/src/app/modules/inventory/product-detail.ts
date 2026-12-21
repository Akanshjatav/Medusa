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
import {
  CATEGORIES_URL,
  InventoryApi,
  MANAGE_CATALOG,
  Product,
  PRODUCTS_URL,
} from './inventory-api';

@Component({
  imports: [DatePipe, MatButtonModule, PageHeader, RouterLink],
  selector: 'app-product-detail',
  templateUrl: './product-detail.html',
})
export class ProductDetail {
  private readonly api = inject(InventoryApi);
  private readonly dialog = inject(MatDialog);

  /** From the address. */
  readonly id = input.required<string>();

  protected readonly url = PRODUCTS_URL;
  protected readonly categoriesUrl = CATEGORIES_URL;
  protected readonly crumbs = [{ label: 'Products', url: PRODUCTS_URL }];
  protected readonly userId = inject(AuthService).user()?.id;
  protected readonly mayManage = inject(AuthService).hasPermission(MANAGE_CATALOG);
  protected readonly product = signal<Product | undefined>(undefined);
  protected readonly state = new ActionState();

  constructor() {
    effect(() => {
      const id = this.id();
      untracked(() => void this.load(id));
    });
  }

  protected async deactivate(product: Product): Promise<void> {
    const data: ConfirmDialogData = {
      title: `Deactivate ${product.code}?`,
      message:
        'It stays in the list and keeps its history, but it can no longer be chosen for new work until you activate it again.',
      action: 'Deactivate',
    };
    const dialog = this.dialog.open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, {
      data,
    });
    if (await firstValueFrom(dialog.afterClosed())) {
      await this.change(product, 'deactivate');
    }
  }

  protected async change(product: Product, operation: 'activate' | 'deactivate'): Promise<void> {
    await this.state.run(async () =>
      this.product.set(await this.api.changeProduct(product.id, operation)),
    );
  }

  private async load(id: string): Promise<void> {
    this.product.set(undefined);
    await this.state.run(async () => this.product.set(await this.api.product(id)));
  }
}
