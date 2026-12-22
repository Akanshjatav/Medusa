import { Component, inject, OnDestroy, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { errorMessage } from '../../core/api/api-error';
import { ActionState } from '../../core/ui/action-state';
import { ProductChoice, SuppliedProduct, SupplierApi } from './supplier-api';

export interface SuppliedProductDialogData {
  readonly supplierId: string;
  /** Absent when adding a product. */
  readonly existing?: SuppliedProduct;
}

interface UnitOption {
  readonly id: string;
  readonly label: string;
}

function label(value: ProductChoice | string | null): string {
  return value && typeof value === 'object' ? `${value.code} · ${value.name}` : '';
}

/** Adds a product a supplier sells, or changes what is known about it. Closes with the saved row. */
@Component({
  imports: [
    MatAutocompleteModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    ReactiveFormsModule,
  ],
  selector: 'app-supplied-product-dialog',
  styles: `
    .fields {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 0 1rem;
      min-width: min(32rem, 80vw);
    }
    .wide {
      grid-column: 1 / -1;
    }
  `,
  template: `
    <h2 mat-dialog-title>{{ data.existing ? 'Change ' + productLabel() : 'Add a product' }}</h2>
    <mat-dialog-content>
      <div class="fields">
        @if (!data.existing) {
          <mat-form-field appearance="outline" class="wide">
            <mat-label>Product</mat-label>
            <input
              matInput
              autocomplete="off"
              placeholder="Type a code or name"
              [formControl]="product"
              [matAutocomplete]="choices"
              (focus)="search('')"
              (input)="typed($any($event.target).value)"
            />
            <mat-autocomplete
              #choices="matAutocomplete"
              requireSelection
              [displayWith]="label"
              (optionSelected)="chosen($event.option.value)"
            >
              @for (choice of choices$(); track choice.id) {
                <mat-option [value]="choice">{{ label(choice) }}</mat-option>
              }
              @if (message()) {
                <mat-option disabled>{{ message() }}</mat-option>
              }
            </mat-autocomplete>
            <mat-error>Choose a product from the list.</mat-error>
          </mat-form-field>
        }
        <mat-form-field appearance="outline">
          <mat-label>Supplier's code</mat-label>
          <input matInput autocomplete="off" [formControl]="code" />
          <mat-error>Use at most 50 characters.</mat-error>
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>Lead time, days</mat-label>
          <input matInput inputmode="numeric" autocomplete="off" [formControl]="leadTime" />
          <mat-error>Enter a whole number from 0 to 365, or leave it empty.</mat-error>
        </mat-form-field>
        <mat-form-field appearance="outline" class="wide">
          <mat-label>Usually bought in</mat-label>
          <mat-select [formControl]="unit">
            <mat-option value=""
              >Base unit{{ baseUnit() ? ' (' + baseUnit() + ')' : '' }}</mat-option
            >
            @for (option of units(); track option.id) {
              <mat-option [value]="option.id">{{ option.label }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
        <mat-form-field appearance="outline" class="wide">
          <mat-label>Note</mat-label>
          <input matInput autocomplete="off" [formControl]="note" />
          <mat-error>Use at most 500 characters.</mat-error>
        </mat-form-field>
      </div>
      <p class="error" role="alert">{{ state.error() }}</p>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button matButton type="button" mat-dialog-close>Cancel</button>
      <button matButton="filled" type="button" [disabled]="state.busy()" (click)="save()">
        Save
      </button>
    </mat-dialog-actions>
  `,
})
export class SuppliedProductDialog implements OnDestroy {
  private readonly api = inject(SupplierApi);
  private readonly dialog =
    inject<MatDialogRef<SuppliedProductDialog, SuppliedProduct>>(MatDialogRef);
  protected readonly data = inject<SuppliedProductDialogData>(MAT_DIALOG_DATA);

  protected readonly label = label;
  protected readonly state = new ActionState();
  protected readonly choices$ = signal<readonly ProductChoice[]>([]);
  protected readonly message = signal('');
  protected readonly units = signal<readonly UnitOption[]>([]);
  protected readonly baseUnit = signal('');
  protected readonly product = new FormControl<ProductChoice | string | null>(null, {
    validators: (control) =>
      this.data.existing || (control.value && typeof control.value === 'object')
        ? null
        : { product: true },
  });
  protected readonly code = new FormControl(this.data.existing?.supplierProductCode ?? '', {
    nonNullable: true,
    validators: [Validators.maxLength(50)],
  });
  protected readonly leadTime = new FormControl(
    this.data.existing?.leadTimeDays == null ? '' : String(this.data.existing.leadTimeDays),
    { nonNullable: true, validators: [Validators.pattern(/^\s*\d{1,3}\s*$/), Validators.max(365)] },
  );
  protected readonly unit = new FormControl(this.data.existing?.purchaseUnit?.id ?? '', {
    nonNullable: true,
  });
  protected readonly note = new FormControl(this.data.existing?.note ?? '', {
    nonNullable: true,
    validators: [Validators.maxLength(500)],
  });
  private timer?: ReturnType<typeof setTimeout>;
  private latest = 0;

  constructor() {
    const existing = this.data.existing;
    if (existing) {
      void this.loadUnits(existing.product.id);
    }
  }

  protected productLabel(): string {
    const product = this.data.existing?.product;
    return product?.code ?? 'product';
  }

  protected typed(text: string): void {
    clearTimeout(this.timer);
    this.timer = setTimeout(() => void this.search(text.trim()), 300);
  }

  protected async search(text: string): Promise<void> {
    const request = ++this.latest;
    try {
      const found = await this.api.findProducts(text);
      if (request === this.latest) {
        this.choices$.set(found.items);
        const more = found.totalItems > found.items.length;
        this.message.set(
          found.totalItems ? (more ? 'Type more to narrow the list.' : '') : 'No products found.',
        );
      }
    } catch (error) {
      if (request === this.latest) {
        this.choices$.set([]);
        this.message.set(errorMessage(error));
      }
    }
  }

  protected chosen(choice: ProductChoice): void {
    this.unit.setValue('');
    void this.loadUnits(choice.id);
  }

  protected async save(): Promise<void> {
    const controls = [this.product, this.code, this.leadTime, this.note];
    controls.forEach((control) => control.markAsTouched());
    if (controls.some((control) => control.invalid) || this.state.busy()) {
      return;
    }
    const picked = this.product.value;
    const productId =
      this.data.existing?.product.id ?? (picked && typeof picked === 'object' ? picked.id : '');
    const leadTime = this.leadTime.value.trim();
    await this.state.run(async () => {
      const saved = await this.api.saveProduct(this.data.supplierId, productId, {
        supplierProductCode: this.code.value,
        leadTimeDays: leadTime ? Number(leadTime) : null,
        purchaseUnitId: this.unit.value || null,
        note: this.note.value,
      });
      this.dialog.close(saved);
    });
  }

  ngOnDestroy(): void {
    clearTimeout(this.timer);
  }

  private async loadUnits(productId: string): Promise<void> {
    try {
      const product = await this.api.productUnits(productId);
      this.baseUnit.set(product.baseUnit.code);
      if (this.unit.value === product.baseUnit.id) {
        this.unit.setValue('');
      }
      this.units.set(
        product.units.map(({ unit, factor }) => ({
          id: unit.id,
          label: `${unit.code} (${+factor} ${product.baseUnit.code})`,
        })),
      );
    } catch {
      // Without Inventory's read permission only the base unit can be chosen.
      this.units.set([]);
    }
  }
}
