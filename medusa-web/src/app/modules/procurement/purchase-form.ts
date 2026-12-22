import { CurrencyPipe } from '@angular/common';
import {
  Component,
  computed,
  DestroyRef,
  effect,
  inject,
  input,
  signal,
  untracked,
  WritableSignal,
} from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import {
  FormControl,
  FormGroup,
  NonNullableFormBuilder,
  ReactiveFormsModule,
  Validators,
} from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { ActionState } from '../../core/ui/action-state';
import { Icon } from '../../core/ui/icon';
import { PageHeader } from '../../core/ui/page-header';
import {
  MANAGE_ORDERS,
  Order,
  ORDERS_URL,
  ProcurementApi,
  ProductUnits,
  Reference,
  REQUEST_PURCHASES,
  Requisition,
  REQUISITIONS_URL,
} from './procurement-api';
import { picked, ProductControl, ProductField, productRequired } from './product-field';

export type PurchaseKind = 'requisition' | 'order';

/** Above zero, up to 15 digits and 4 decimals; the backend checks it against the unit. */
const QUANTITY = /^\s*(?!0*(\.0*)?\s*$)\d{1,15}(\.\d{1,4})?\s*$/;
/** Zero or more, up to 15 digits and 4 decimals. */
const PRICE = /^\s*\d{1,15}(\.\d{1,4})?\s*$/;
/** The backend's limit of lines per document. */
const MAX_LINES = 200;

interface Line {
  readonly form: FormGroup<{
    product: ProductControl;
    unitId: FormControl<string>;
    quantity: FormControl<string>;
    unitPrice: FormControl<string>;
    note: FormControl<string>;
  }>;
  /** The chosen product's units, once loaded. */
  readonly units: WritableSignal<ProductUnits | undefined>;
}

const TEXTS: Record<PurchaseKind, { name: string; url: string; crumb: string }> = {
  requisition: { name: 'requisition', url: REQUISITIONS_URL, crumb: 'Purchase requisitions' },
  order: { name: 'purchase order', url: ORDERS_URL, crumb: 'Purchase orders' },
};

/**
 * Creates or changes a draft requisition or purchase order. The rules match RequisitionRequest and
 * PurchaseOrderRequest in the backend. An order may be saved without prices, but needs them all to
 * be submitted.
 */
@Component({
  imports: [
    CurrencyPipe,
    Icon,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    PageHeader,
    ProductField,
    ReactiveFormsModule,
    RouterLink,
  ],
  selector: 'app-purchase-form',
  styles: `
    .form-page {
      max-width: 64rem;
    }
    .pair {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(14rem, 1fr));
      gap: 0 1rem;
    }
    .lines {
      display: flex;
      flex-direction: column;
      align-items: flex-start;
      gap: 0.5rem;
      margin: 0;
      padding: 0;
      border: 0;
    }
    legend {
      padding: 0 0 0.75rem;
      font-weight: 600;
    }
    .line {
      display: flex;
      flex-wrap: wrap;
      align-items: flex-start;
      gap: 0.5rem;
      width: 100%;
    }
    .line app-product-field {
      flex: 3 1 16rem;
    }
    .line mat-form-field {
      flex: 1 1 6.5rem;
      min-width: 0;
    }
    .line .line-note {
      flex: 2 1 10rem;
    }
    .line button {
      margin-top: 0.5rem;
    }
    .total {
      margin: 0;
      font-weight: 600;
    }
  `,
  templateUrl: './purchase-form.html',
})
export class PurchaseForm {
  private readonly api = inject(ProcurementApi);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly builder = inject(NonNullableFormBuilder);
  private readonly destroyed = inject(DestroyRef);

  /** From the route. */
  readonly kind = input.required<PurchaseKind>();
  /** From the address when changing a draft. */
  readonly id = input<string>();

  protected readonly maxLines = MAX_LINES;
  protected readonly ordering = computed(() => this.kind() === 'order');
  protected readonly texts = computed(() => TEXTS[this.kind()]);
  protected readonly allowed = computed(() =>
    this.auth.hasPermission(this.ordering() ? MANAGE_ORDERS : REQUEST_PURCHASES),
  );
  protected readonly editing = signal<Requisition | Order | undefined>(undefined);
  protected readonly title = computed(() =>
    this.id() ? `Edit ${this.editing()?.number ?? this.texts().name}` : `New ${this.texts().name}`,
  );
  protected readonly crumbs = computed(() => [
    { label: this.texts().crumb, url: this.texts().url },
  ]);
  protected readonly suppliers = signal<readonly Reference[]>([]);
  protected readonly warehouses = signal<readonly Reference[]>([]);
  protected readonly state = new ActionState();
  protected readonly lines = signal<readonly Line[]>([]);
  protected readonly form = this.builder.group({
    supplierId: [''],
    warehouseId: ['', [Validators.required]],
    currency: ['', [Validators.pattern(/^\s*[A-Za-z]{3}\s*$/)]],
    date: [''],
    supplierReference: ['', [Validators.maxLength(100)]],
    note: ['', [Validators.maxLength(2000)]],
    lines: this.builder.array<Line['form']>([]),
  });
  private readonly values = toSignal(this.form.valueChanges, { initialValue: this.form.value });
  /** The order's total so far, when every line has a price. */
  protected readonly total = computed(() => {
    const lines = this.values().lines ?? [];
    let sum = 0;
    for (const line of lines) {
      if (
        !line.unitPrice?.trim() ||
        !PRICE.test(line.unitPrice) ||
        !QUANTITY.test(line.quantity ?? '')
      ) {
        return undefined;
      }
      sum += +line.unitPrice * +line.quantity!;
    }
    return lines.length ? sum : undefined;
  });
  protected readonly currency = computed(
    () => (this.values().currency ?? '').trim().toUpperCase() || 'INR',
  );

  constructor() {
    effect(() => {
      const ordering = this.ordering();
      const id = this.id();
      untracked(() => void this.start(ordering, id));
    });
  }

  protected addLine(): Line {
    const line: Line = {
      form: this.builder.group({
        product: new FormControl<ProductControl['value']>(null, productRequired),
        unitId: ['', [Validators.required]],
        quantity: ['', [Validators.required, Validators.pattern(QUANTITY)]],
        unitPrice: ['', [Validators.pattern(PRICE)]],
        note: ['', [Validators.maxLength(500)]],
      }),
      units: signal<ProductUnits | undefined>(undefined),
    };
    line.form.controls.product.valueChanges
      .pipe(takeUntilDestroyed(this.destroyed))
      .subscribe((value) => void this.loadUnits(line, picked(value)?.id));
    this.form.controls.lines.push(line.form);
    this.lines.update((lines) => [...lines, line]);
    return line;
  }

  protected removeLine(index: number): void {
    this.form.controls.lines.removeAt(index);
    this.lines.update((lines) => lines.filter((_, other) => other !== index));
  }

  protected unitsOf(line: Line): readonly Reference[] {
    const product = line.units();
    return product ? [product.baseUnit, ...product.units.map((other) => other.unit)] : [];
  }

  /** How many base units one of the chosen unit is, when it is not the base unit. */
  protected factorOf(line: Line): string | undefined {
    const product = line.units();
    const unitId = line.form.controls.unitId.value;
    const factor = product?.units.find((other) => other.unit.id === unitId)?.factor;
    return factor ? `1 = ${+factor} ${product!.baseUnit.code}` : undefined;
  }

  protected async submit(): Promise<void> {
    if (this.ordering() && !this.form.controls.supplierId.value) {
      this.form.controls.supplierId.setErrors({ required: true });
    }
    if (this.form.invalid || this.state.busy()) {
      this.form.markAllAsTouched();
      return;
    }
    const value = this.form.getRawValue();
    const lines = value.lines.map((line) => ({
      productId: picked(line.product)!.id,
      unitId: line.unitId,
      quantity: line.quantity.trim(),
      note: line.note,
    }));
    const id = this.id();
    await this.state.run(async () => {
      let saved: { id: string };
      if (this.ordering()) {
        const changes = {
          supplierId: value.supplierId,
          warehouseId: value.warehouseId,
          currency: value.currency.trim().toUpperCase() || null,
          expectedOn: value.date || null,
          supplierReference: value.supplierReference,
          note: value.note,
          lines: lines.map((line, index) => ({
            ...line,
            unitPrice: value.lines[index].unitPrice.trim() || null,
          })),
        };
        saved = id ? await this.api.updateOrder(id, changes) : await this.api.createOrder(changes);
      } else {
        const changes = {
          warehouseId: value.warehouseId,
          neededBy: value.date || null,
          note: value.note,
          lines,
        };
        saved = id
          ? await this.api.updateRequisition(id, changes)
          : await this.api.createRequisition(changes);
      }
      await this.router.navigate([this.texts().url, saved.id]);
    });
  }

  private async start(ordering: boolean, id: string | undefined): Promise<void> {
    this.form.controls.lines.clear();
    this.lines.set([]);
    if (!id) {
      this.addLine();
    }
    await this.state.run(async () => {
      const [warehouses, suppliers, existing] = await Promise.all([
        this.api.warehouseOptions(),
        ordering ? this.api.supplierOptions() : Promise.resolve([]),
        id
          ? ordering
            ? this.api.order(id)
            : this.api.requisition(id)
          : Promise.resolve(undefined),
      ]);
      this.warehouses.set(warehouses);
      this.suppliers.set(suppliers);
      if (existing) {
        this.fill(existing);
      }
    });
  }

  private fill(existing: Requisition | Order): void {
    this.editing.set(existing);
    const order = 'supplier' in existing ? existing : undefined;
    this.form.patchValue({
      supplierId: order?.supplier.id ?? '',
      warehouseId: existing.warehouse.id,
      currency: order?.currency ?? '',
      date: (order ? order.expectedOn : (existing as Requisition).neededBy) ?? '',
      supplierReference: order?.supplierReference ?? '',
      note: existing.note ?? '',
    });
    const lines = order ? order.lines : existing.lines;
    for (const existingLine of lines) {
      const line = this.addLine();
      // The unit first, so that loading the product's units keeps it.
      line.form.controls.unitId.setValue(existingLine.unit.id);
      line.form.patchValue({
        product: {
          id: existingLine.product.id,
          code: existingLine.product.code ?? '?',
          name: existingLine.product.name ?? 'A product that is no longer available',
        },
        quantity: String(existingLine.quantity),
        unitPrice:
          'unitPrice' in existingLine && existingLine.unitPrice !== null
            ? String(existingLine.unitPrice)
            : '',
        note: existingLine.note ?? '',
      });
    }
  }

  private async loadUnits(line: Line, id: string | undefined): Promise<void> {
    if (line.units()?.id === id) {
      return;
    }
    const keep = line.form.controls.unitId.value;
    line.units.set(undefined);
    if (!id) {
      line.form.controls.unitId.setValue('');
      return;
    }
    try {
      const [product, usual] = await Promise.all([this.api.productUnits(id), this.usualUnit(id)]);
      if (picked(line.form.controls.product.value)?.id !== id) {
        return;
      }
      line.units.set(product);
      const choices = [product.baseUnit.id, ...product.units.map((other) => other.unit.id)];
      const unit = [keep, usual].find((candidate) => candidate && choices.includes(candidate));
      line.form.controls.unitId.setValue(unit ?? product.baseUnit.id);
    } catch {
      line.form.controls.unitId.setValue(keep);
    }
  }

  /** The unit the chosen supplier usually sells the product in, if known. */
  private async usualUnit(productId: string): Promise<string | undefined> {
    const supplierId = this.form.controls.supplierId.value;
    if (!this.ordering() || !supplierId) {
      return undefined;
    }
    try {
      return await this.api.purchaseUnit(supplierId, productId);
    } catch {
      return undefined;
    }
  }
}
