import { DatePipe } from '@angular/common';
import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { ActionState } from '../../core/ui/action-state';
import { PageHeader } from '../../core/ui/page-header';
import {
  CATEGORIES_URL,
  Category,
  InventoryApi,
  MANAGE_CATALOG,
  PRODUCTS_URL,
} from './inventory-api';

@Component({
  imports: [DatePipe, MatButtonModule, PageHeader, RouterLink],
  selector: 'app-category-detail',
  templateUrl: './category-detail.html',
})
export class CategoryDetail {
  private readonly api = inject(InventoryApi);

  /** From the address. */
  readonly id = input.required<string>();

  protected readonly url = CATEGORIES_URL;
  protected readonly productsUrl = PRODUCTS_URL;
  protected readonly crumbs = [{ label: 'Categories', url: CATEGORIES_URL }];
  protected readonly userId = inject(AuthService).user()?.id;
  protected readonly mayManage = inject(AuthService).hasPermission(MANAGE_CATALOG);
  protected readonly category = signal<Category | undefined>(undefined);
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
