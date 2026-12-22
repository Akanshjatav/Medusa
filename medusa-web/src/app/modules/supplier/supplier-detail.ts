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
import { Icon } from '../../core/ui/icon';
import { PageHeader } from '../../core/ui/page-header';
import { SuppliedProductDialog, SuppliedProductDialogData } from './supplied-product-dialog';
import {
  MANAGE_SUPPLIERS,
  PRODUCT_URL,
  SuppliedProduct,
  Supplier,
  SUPPLIER_CATEGORIES_URL,
  SupplierApi,
  SUPPLIERS_URL,
} from './supplier-api';

/** A supplier and the products it sells. */
@Component({
  imports: [DatePipe, Icon, MatButtonModule, MatTableModule, PageHeader, RouterLink],
  selector: 'app-supplier-detail',
  styles: `
    .section-title {
      margin: 0;
      font-size: 1rem;
    }
    td.actions {
      text-align: right;
      white-space: nowrap;
    }
  `,
  templateUrl: './supplier-detail.html',
})
export class SupplierDetail {
  private readonly api = inject(SupplierApi);
  private readonly dialog = inject(MatDialog);

  /** From the address. */
  readonly id = input.required<string>();

  protected readonly url = SUPPLIERS_URL;
  protected readonly categoriesUrl = SUPPLIER_CATEGORIES_URL;
  protected readonly productUrl = PRODUCT_URL;
  protected readonly crumbs = [{ label: 'Suppliers', url: SUPPLIERS_URL }];
  protected readonly userId = inject(AuthService).user()?.id;
  protected readonly mayManage = inject(AuthService).hasPermission(MANAGE_SUPPLIERS);
  protected readonly supplier = signal<Supplier | undefined>(undefined);
  protected readonly products = signal<readonly SuppliedProduct[]>([]);
  protected readonly columns = this.mayManage
    ? ['product', 'code', 'leadTime', 'unit', 'note', 'actions']
    : ['product', 'code', 'leadTime', 'unit', 'note'];
  protected readonly state = new ActionState();

  constructor() {
    effect(() => {
      const id = this.id();
      untracked(() => void this.load(id));
    });
  }

  protected async deactivate(supplier: Supplier): Promise<void> {
    const data: ConfirmDialogData = {
      title: `Deactivate ${supplier.code}?`,
      message:
        'It stays in the list and keeps its history, but it can no longer be chosen for new orders until you activate it again.',
      action: 'Deactivate',
    };
    if (await this.confirm(data)) {
      await this.change(supplier, 'deactivate');
    }
  }

  protected async change(supplier: Supplier, operation: 'activate' | 'deactivate'): Promise<void> {
    await this.state.run(async () =>
      this.supplier.set(await this.api.change(supplier.id, operation)),
    );
  }

  protected async edit(existing?: SuppliedProduct): Promise<void> {
    const data: SuppliedProductDialogData = { supplierId: this.id(), existing };
    const dialog = this.dialog.open<
      SuppliedProductDialog,
      SuppliedProductDialogData,
      SuppliedProduct
    >(SuppliedProductDialog, { data });
    if (await firstValueFrom(dialog.afterClosed())) {
      await this.refresh();
    }
  }

  protected async remove(row: SuppliedProduct): Promise<void> {
    const data: ConfirmDialogData = {
      title: `Remove ${row.product.code ?? 'this product'}?`,
      message: 'The supplier will no longer be listed as selling it. You can add it again later.',
      action: 'Remove',
    };
    if (await this.confirm(data)) {
      await this.state.run(async () => {
        await this.api.removeProduct(this.id(), row.product.id);
        await this.refresh();
      });
    }
  }

  private async confirm(data: ConfirmDialogData): Promise<boolean> {
    const dialog = this.dialog.open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, {
      data,
    });
    return (await firstValueFrom(dialog.afterClosed())) === true;
  }

  private async load(id: string): Promise<void> {
    this.supplier.set(undefined);
    await this.state.run(async () => {
      const [supplier, products] = await Promise.all([
        this.api.supplier(id),
        this.api.products(id),
      ]);
      this.products.set(products);
      this.supplier.set(supplier);
    });
  }

  private async refresh(): Promise<void> {
    const id = this.id();
    const [supplier, products] = await Promise.all([this.api.supplier(id), this.api.products(id)]);
    this.products.set(products);
    this.supplier.set(supplier);
  }
}
