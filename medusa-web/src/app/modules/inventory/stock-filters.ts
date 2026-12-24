import { Component, effect, inject, input, output, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl } from '@angular/forms';
import { MatFormFieldModule } from '@angular/material/form-field';
import { AuthService } from '../../core/auth/auth.service';
import { ChoiceField } from '../../core/ui/choice-field';
import { InventoryApi } from './inventory-api';
import { PickedProduct, pickedProduct, ProductPicker } from './product-picker';

/** The product and warehouse filters that the stock lists share. Values are IDs, empty for all. */
@Component({
  imports: [ChoiceField, MatFormFieldModule, ProductPicker],
  selector: 'app-stock-filters',
  styles: `
    :host {
      display: contents;
    }
    app-product-picker,
    mat-form-field {
      width: 16rem;
      max-width: 100%;
    }
  `,
  template: `
    @if (withProduct()) {
      <app-product-picker
        [control]="picker"
        placeholder="All products"
        [includeInactive]="true"
        subscriptSizing="dynamic"
      />
    }
    @if (mayReadWarehouses) {
      <app-choice-field
        label="Warehouse"
        noun="warehouse"
        filter
        [control]="warehouseFilter"
        [source]="warehouses"
        (picked)="changed.emit({ warehouse: $event?.id ?? '' })"
      />
    }
  `,
})
export class StockFilters {
  private readonly api = inject(InventoryApi);

  readonly product = input('');
  readonly warehouse = input('');
  readonly withProduct = input(true);
  readonly changed = output<Record<string, string>>();

  protected readonly picker = new FormControl<PickedProduct | string | null>(null);
  protected readonly warehouses = this.api.allWarehouses;
  protected readonly warehouseFilter = new FormControl('', { nonNullable: true });
  protected readonly mayReadWarehouses = inject(AuthService).hasPermission(
    'warehouse.warehouse.read',
  );

  constructor() {
    this.picker.valueChanges.pipe(takeUntilDestroyed()).subscribe((value) => {
      const id = pickedProduct(value)?.id ?? '';
      // A text is something still being typed; only an emptied field removes the filter.
      if ((id || !value) && id !== this.product()) {
        this.changed.emit({ product: id });
      }
    });
    effect(() => {
      const id = this.product();
      untracked(() => void this.showProduct(id));
    });
    effect(() => this.warehouseFilter.setValue(this.warehouse()));
  }

  /** Shows the name of a product that came from the address. */
  private async showProduct(id: string): Promise<void> {
    if (!id) {
      this.picker.setValue(null, { emitEvent: false });
    } else if (pickedProduct(this.picker.value)?.id !== id) {
      try {
        const product = await this.api.product(id);
        if (this.product() === id) {
          this.picker.setValue(product, { emitEvent: false });
        }
      } catch {
        // The list is still filtered; only the name is missing.
      }
    }
  }
}
