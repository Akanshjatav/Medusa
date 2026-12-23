import { Component, inject, input, OnDestroy, signal } from '@angular/core';
import {
  AbstractControl,
  FormControl,
  ReactiveFormsModule,
  ValidationErrors,
} from '@angular/forms';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { errorMessage } from '../../core/api/api-error';
import { PlanningApi, ProductChoice } from './planning-api';

/** The chosen product, or a text while the user is still typing. */
export type ProductControl = FormControl<ProductChoice | string | null>;

export function picked(value: ProductChoice | string | null): ProductChoice | undefined {
  return value && typeof value === 'object' ? value : undefined;
}

export function productRequired(control: AbstractControl): ValidationErrors | null {
  return picked(control.value) ? null : { product: true };
}

function label(value: ProductChoice | string | null): string {
  const product = picked(value);
  return product ? `${product.code} · ${product.name}` : '';
}

/** Finds an active product of Inventory by typing part of its code or name. */
@Component({
  imports: [MatAutocompleteModule, MatFormFieldModule, MatInputModule, ReactiveFormsModule],
  selector: 'app-planning-product-field',
  styles: `
    mat-form-field {
      width: 100%;
    }
  `,
  template: `
    <mat-form-field appearance="outline">
      <mat-label>Product</mat-label>
      <input
        matInput
        autocomplete="off"
        placeholder="Type a code or name"
        required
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
export class PlanningProductField implements OnDestroy {
  private readonly api = inject(PlanningApi);

  readonly control = input.required<ProductControl>();

  protected readonly label = label;
  protected readonly products = signal<readonly ProductChoice[]>([]);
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
      const found = await this.api.findProducts(text);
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
