import { Component, effect, inject, input, output, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl } from '@angular/forms';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { InventoryApi, WarehouseReference } from './inventory-api';
import { PickedProduct, pickedProduct, ProductPicker } from './product-picker';

/** The product and warehouse filters that the stock lists share. Values are IDs, empty for all. */
@Component({
  imports: [MatFormFieldModule, MatSelectModule, ProductPicker],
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
    @if (warehouses(); as warehouses) {
      <mat-form-field appearance="outline" subscriptSizing="dynamic">
        <mat-label>Warehouse</mat-label>
        <mat-select
          [value]="warehouse()"
          (selectionChange)="changed.emit({ warehouse: $event.value })"
        >
          <mat-option value="">All warehouses</mat-option>
          @for (option of warehouses; track option.id) {
            <mat-option [value]="option.id">{{ option.code }} · {{ option.name }}</mat-option>
          }
        </mat-select>
      </mat-form-field>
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
  /** Undefined until loaded, or when the user may not read warehouses. */
  protected readonly warehouses = signal<readonly WarehouseReference[] | undefined>(undefined);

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
    void this.api.warehouses().then((found) => this.warehouses.set(found));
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
