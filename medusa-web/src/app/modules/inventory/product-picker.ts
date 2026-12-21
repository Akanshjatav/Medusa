import { Component, inject, input, OnDestroy, signal } from '@angular/core';
import {
  AbstractControl,
  FormControl,
  ReactiveFormsModule,
  ValidationErrors,
} from '@angular/forms';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatFormFieldModule, SubscriptSizing } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { errorMessage } from '../../core/api/api-error';
import { InventoryApi } from './inventory-api';

export interface PickedProduct {
  readonly id: string;
  readonly code: string;
  readonly name: string;
}

/** The chosen product, or a text while the user is still typing. */
export type ProductControl = FormControl<PickedProduct | string | null>;

export function pickedProduct(value: PickedProduct | string | null): PickedProduct | undefined {
  return value && typeof value === 'object' ? value : undefined;
}

export function productRequired(control: AbstractControl): ValidationErrors | null {
  return pickedProduct(control.value) ? null : { product: true };
}

function label(value: PickedProduct | string | null): string {
  const product = pickedProduct(value);
  return product ? `${product.code} · ${product.name}` : '';
}

/** Finds a product by typing part of its code or name. Text that is not a choice is cleared. */
@Component({
  imports: [MatAutocompleteModule, MatFormFieldModule, MatInputModule, ReactiveFormsModule],
  selector: 'app-product-picker',
  styles: `
    mat-form-field {
      width: 100%;
    }
  `,
  template: `
    <mat-form-field appearance="outline" [subscriptSizing]="subscriptSizing()">
      <mat-label>Product</mat-label>
      <input
        matInput
        autocomplete="off"
        [placeholder]="placeholder()"
        [required]="required()"
        [formControl]="control()"
        [matAutocomplete]="choices"
        (focus)="search('')"
        (input)="typed($any($event.target).value)"
      />
      <mat-autocomplete #choices="matAutocomplete" requireSelection [displayWith]="label">
        @for (product of products(); track product.id) {
          <mat-option [value]="product">{{ label(product) }}</mat-option>
        }
        @if (message()) {
          <mat-option disabled>{{ message() }}</mat-option>
        }
      </mat-autocomplete>
      <mat-error>Choose a product from the list.</mat-error>
    </mat-form-field>
  `,
})
export class ProductPicker implements OnDestroy {
  private readonly api = inject(InventoryApi);

  readonly control = input.required<ProductControl>();
  readonly placeholder = input('Type a code or name');
  /** Whether inactive products can be chosen too, for looking at the past. */
  readonly includeInactive = input(false);
  /** Marks the field as required; the control checks it with {@link productRequired}. */
  readonly required = input(false);
  readonly subscriptSizing = input<SubscriptSizing>('fixed');

  protected readonly label = label;
  protected readonly products = signal<readonly PickedProduct[]>([]);
  protected readonly message = signal('');
  private timer?: ReturnType<typeof setTimeout>;
  private latest = 0;

  protected typed(text: string): void {
    clearTimeout(this.timer);
    this.timer = setTimeout(() => void this.search(text.trim()), 300);
  }

  protected async search(text: string): Promise<void> {
    const request = ++this.latest;
    try {
      const found = await this.api.products({
        page: 0,
        size: 20,
        search: text,
        status: this.includeInactive() ? undefined : 'active',
        category: '',
        sort: 'code',
        direction: 'asc',
      });
      if (request === this.latest) {
        this.products.set(found.items);
        const more = found.totalItems > found.items.length;
        this.message.set(
          found.totalItems ? (more ? 'Type more to narrow the list.' : '') : 'No products found.',
        );
      }
    } catch (error) {
      if (request === this.latest) {
        this.products.set([]);
        this.message.set(errorMessage(error));
      }
    }
  }

  ngOnDestroy(): void {
    clearTimeout(this.timer);
  }
}
