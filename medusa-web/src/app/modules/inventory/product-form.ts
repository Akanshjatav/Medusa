import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { Router, RouterLink } from '@angular/router';
import {
  CustomFieldGroup,
  CustomFieldInputs,
  customFieldGroup,
  customValues,
} from '../../core/metadata/custom-field-inputs';
import { CustomFieldApi, CustomFieldDefinition } from '../../core/metadata/custom-fields';
import { ActionState } from '../../core/ui/action-state';
import { Icon } from '../../core/ui/icon';
import { Crumb, PageHeader } from '../../core/ui/page-header';
import {
  Category,
  InventoryApi,
  Product,
  PRODUCT_ENTITY,
  PRODUCTS_URL,
  Unit,
  UNITS_URL,
  WarehouseReference,
} from './inventory-api';

/** Up to 15 digits and 4 decimals, greater than zero; the backend checks it against the base unit. */
const FACTOR = /^\s*(?!0*(\.0*)?\s*$)\d{1,15}(\.\d{1,4})?\s*$/;

/**
 * Creates a product, or edits one when the address has its ID, then opens it. The rules match
 * CreateProductRequest and UpdateProductRequest in the backend. Code and base unit cannot be
 * edited. The other units are rows; saving sends the complete list. Additional details are the
 * published custom fields; saving sends all of them.
 */
@Component({
  imports: [
    CustomFieldInputs,
    Icon,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    PageHeader,
    ReactiveFormsModule,
    RouterLink,
  ],
  selector: 'app-product-form',
  styles: `
    .rows {
      display: flex;
      flex-direction: column;
      align-items: flex-start;
      gap: 0.5rem;
      margin: 0;
      padding: 0;
      border: 0;
    }
    legend {
      padding: 0;
      font-weight: 600;
    }
    .unit-row {
      display: flex;
      align-items: flex-start;
      gap: 0.5rem;
      width: 100%;
    }
    .unit-row mat-form-field {
      flex: 1;
    }
    .unit-row button {
      margin-top: 0.5rem;
    }
    .details {
      align-items: stretch;
      margin-top: 1rem;
    }
  `,
  templateUrl: './product-form.html',
})
export class ProductForm {
  private readonly api = inject(InventoryApi);
  private readonly router = inject(Router);
  private readonly builder = inject(NonNullableFormBuilder);
  private readonly customFields = inject(CustomFieldApi);

  /** From the address; absent for a new product. */
  readonly id = input<string>();

  protected readonly unitsUrl = UNITS_URL;
  protected readonly editing = signal<Product | undefined>(undefined);
  protected readonly units = signal<readonly Unit[] | undefined>(undefined);
  protected readonly categories = signal<readonly Category[]>([]);
  /** Undefined when the user may not read warehouses. */
  protected readonly warehouses = signal<readonly WarehouseReference[] | undefined>([]);
  protected readonly state = new ActionState();
  protected readonly fields = signal<readonly CustomFieldDefinition[]>([]);
  protected custom: CustomFieldGroup = customFieldGroup([]);
  protected readonly form = this.builder.group({
    code: [
      '',
      [Validators.required, Validators.pattern(/^\s*[A-Za-z0-9][A-Za-z0-9_./-]{0,39}\s*$/)],
    ],
    name: ['', [Validators.required, Validators.pattern(/\S/), Validators.maxLength(200)]],
    description: ['', [Validators.maxLength(2000)]],
    baseUnitId: ['', [Validators.required]],
    categoryId: [''],
    defaultWarehouseId: [''],
    units: this.builder.array<ReturnType<ProductForm['unitRow']>>([]),
  });
  protected readonly crumbs = computed<Crumb[]>(() => {
    const product = this.editing();
    const list = { label: 'Products', url: PRODUCTS_URL };
    return product ? [list, { label: product.code, url: `${PRODUCTS_URL}/${product.id}` }] : [list];
  });
  protected readonly cancelUrl = computed(() =>
    this.id() ? `${PRODUCTS_URL}/${this.id()}` : PRODUCTS_URL,
  );

  constructor() {
    effect(() => {
      const id = this.id();
      untracked(() => void this.load(id));
    });
  }

  protected get unitRows() {
    return this.form.controls.units;
  }

  /** The code of the chosen base unit, for the factor labels. */
  protected baseCode(): string {
    const id = this.form.controls.baseUnitId.value;
    return this.units()?.find((unit) => unit.id === id)?.code ?? 'base units';
  }

  /** Units that can be another unit: not the base unit. */
  protected otherUnits(): readonly Unit[] {
    const base = this.form.controls.baseUnitId.value;
    return (this.units() ?? []).filter((unit) => unit.id !== base);
  }

  protected addUnit(): void {
    this.unitRows.push(this.unitRow());
  }

  protected removeUnit(index: number): void {
    this.unitRows.removeAt(index);
  }

  protected async submit(): Promise<void> {
    if (this.form.invalid || this.custom.invalid || this.state.busy()) {
      this.form.markAllAsTouched();
      this.custom.markAllAsTouched();
      return;
    }
    const value = this.form.getRawValue();
    const changes = {
      name: value.name,
      description: value.description,
      categoryId: value.categoryId || null,
      defaultWarehouseId: value.defaultWarehouseId || null,
      units: value.units.map(({ unitId, factor }) => ({ unitId, factor: factor.trim() })),
      customAttributes: customValues(this.custom),
    };
    const id = this.id();
    await this.state.run(async () => {
      const saved = id
        ? await this.api.updateProduct(id, changes)
        : await this.api.createProduct({
            ...changes,
            code: value.code,
            baseUnitId: value.baseUnitId,
          });
      await this.router.navigate([PRODUCTS_URL, saved.id]);
    });
  }

  private unitRow(unitId = '', factor = '') {
    return this.builder.group({
      unitId: [unitId, [Validators.required]],
      factor: [factor, [Validators.required, Validators.pattern(FACTOR)]],
    });
  }

  private async load(id: string | undefined): Promise<void> {
    if (id) {
      this.form.controls.code.disable();
      this.form.controls.baseUnitId.disable();
    }
    await this.state.run(async () => {
      const [options, warehouses, product, fields] = await Promise.all([
        this.api.options(),
        this.api.activeWarehouses(),
        id ? this.api.product(id) : Promise.resolve(undefined),
        this.customFields.published(PRODUCT_ENTITY),
      ]);
      this.fields.set(fields);
      this.custom = customFieldGroup(fields, product?.customAttributes);
      this.units.set(options.units);
      this.categories.set(options.categories);
      const current = product?.defaultWarehouse;
      // A default warehouse deactivated since it was chosen may stay, so it must stay choosable.
      this.warehouses.set(
        current && warehouses && !warehouses.some((warehouse) => warehouse.id === current.id)
          ? [current, ...warehouses]
          : warehouses,
      );
      if (product) {
        this.editing.set(product);
        for (const other of product.units) {
          this.unitRows.push(this.unitRow(other.unit.id, String(+other.factor)));
        }
        this.form.patchValue({
          code: product.code,
          name: product.name,
          description: product.description ?? '',
          baseUnitId: product.baseUnit.id,
          categoryId: product.category?.id ?? '',
          defaultWarehouseId: product.defaultWarehouse?.id ?? '',
        });
      }
    });
  }
}
