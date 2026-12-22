import { DatePipe } from '@angular/common';
import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { ActionState } from '../../core/ui/action-state';
import { PageHeader } from '../../core/ui/page-header';
import {
  SUPPLIER_CATEGORIES_URL,
  SupplierCategory,
  SupplierApi,
  MANAGE_SUPPLIERS,
  SUPPLIERS_URL,
} from './supplier-api';

@Component({
  imports: [DatePipe, MatButtonModule, PageHeader, RouterLink],
  selector: 'app-supplier-category-detail',
  templateUrl: './category-detail.html',
})
export class SupplierCategoryDetail {
  private readonly api = inject(SupplierApi);

  /** From the address. */
  readonly id = input.required<string>();

  protected readonly url = SUPPLIER_CATEGORIES_URL;
  protected readonly suppliersUrl = SUPPLIERS_URL;
  protected readonly crumbs = [{ label: 'Supplier categories', url: SUPPLIER_CATEGORIES_URL }];
  protected readonly mayManage = inject(AuthService).hasPermission(MANAGE_SUPPLIERS);
  protected readonly category = signal<SupplierCategory | undefined>(undefined);
  protected readonly state = new ActionState();

  constructor() {
    effect(() => {
      const id = this.id();
      untracked(() => void this.load(id));
    });
  }

  private async load(id: string): Promise<void> {
    this.category.set(undefined);
    await this.state.run(async () => this.category.set(await this.api.category(id)));
  }
}
