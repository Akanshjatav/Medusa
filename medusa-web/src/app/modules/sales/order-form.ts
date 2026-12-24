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
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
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
import { Choice, ChoiceField } from '../../core/ui/choice-field';
import { Icon } from '../../core/ui/icon';
import { PageHeader } from '../../core/ui/page-header';
import {
  MANAGE_ORDERS,
  Order,
  ORDERS_URL,
  ProductUnits,
  Reference,
  SalesOrderApi,
} from './order-api';
import { picked, ProductControl, productRequired, SalesProductField } from './product-field';
import { Address, addressLines, SalesApi } from './sales-api';

/** Above zero, up to 15 digits and 4 decimals; the backend checks it against the unit. */
const QUANTITY = /^\s*(?!0*(\.0*)?\s*$)\d{1,15}(\.\d{1,4})?\s*$/;
/** The backend's limit of lines per order. */
const MAX_LINES = 200;

interface Line {
  readonly form: FormGroup<{
    product: ProductControl;
    unitId: FormControl<string>;
    quantity: FormControl<string>;
    note: FormControl<string>;
  }>;
  /** The chosen product's units, once loaded. */
  readonly units: WritableSignal<ProductUnits | undefined>;
  /** What the chosen warehouse has available of the product, in its base unit. */
  readonly available: WritableSignal<number | undefined>;
}

/**
 * Creates or changes a draft sales order. The rules match SalesOrderRequest in the backend. The
 * delivery address is one of the customer's; the order keeps a copy of it.
 */
@Component({
  imports: [
    Icon,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    ChoiceField,
    MatSelectModule,
    PageHeader,
    ReactiveFormsModule,
    RouterLink,
    SalesProductField,
  ],
  selector: 'app-sales-order-form',
  styles: `
    .form-page {
      max-width: 64rem;
    }
    .pair {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(14rem, 1fr));
      gap: 1rem;
      margin-bottom: 1rem;
    }
    .lines {
      display: flex;
      flex-direction: column;
      align-items: flex-start;
      gap: 0.5rem;
      margin: 1.25rem 0 0;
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
    .line app-sales-product-field {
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
  `,
  templateUrl: './order-form.html',
})
export class SalesOrderForm {
  private readonly api = inject(SalesOrderApi);
  private readonly customersApi = inject(SalesApi);
  private readonly router = inject(Router);
  private readonly builder = inject(NonNullableFormBuilder);
  private readonly destroyed = inject(DestroyRef);

  /** From the address when changing a draft. */
  readonly id = input<string>();

  protected readonly maxLines = MAX_LINES;
  protected readonly url = ORDERS_URL;
  protected readonly allowed = inject(AuthService).hasPermission(MANAGE_ORDERS);
  protected readonly editing = signal<Order | undefined>(undefined);
  protected readonly title = computed(() =>
    this.id() ? `Edit ${this.editing()?.number ?? 'sales order'}` : 'New sales order',
  );
  protected readonly crumbs = [{ label: 'Sales orders', url: ORDERS_URL }];
  protected readonly customers = this.api.customers;
  protected readonly addresses = signal<readonly Address[]>([]);
  protected readonly warehouses = this.api.warehouses;
  /** Chosen at once for a new order when there is no other. */
  protected readonly onlyWarehouse = signal<Choice | null>(null);
  protected readonly state = new ActionState();
  protected readonly lines = signal<readonly Line[]>([]);
  protected readonly form = this.builder.group({
    customerId: ['', [Validators.required]],
    deliveryAddressId: [''],
    warehouseId: ['', [Validators.required]],
    requestedOn: [''],
    customerReference: ['', [Validators.maxLength(100)]],
    note: ['', [Validators.maxLength(2000)]],
    lines: this.builder.array<Line['form']>([]),
  });

  constructor() {
    effect(() => {
      const id = this.id();
      untracked(() => void this.start(id));
    });
    this.form.controls.customerId.valueChanges
      .pipe(takeUntilDestroyed(this.destroyed))
      .subscribe((id) => void this.loadAddresses(id, ''));
    this.form.controls.warehouseId.valueChanges
      .pipe(takeUntilDestroyed(this.destroyed))
      .subscribe(() => this.lines().forEach((line) => void this.loadAvailable(line)));
  }

  protected addressLabel(address: Address): string {
    return `${address.label}: ${addressLines(address).join(', ')}`;
  }

  protected addLine(): Line {
    const line: Line = {
      form: this.builder.group({
        product: new FormControl<ProductControl['value']>(null, productRequired),
        unitId: ['', [Validators.required]],
        quantity: ['', [Validators.required, Validators.pattern(QUANTITY)]],
        note: ['', [Validators.maxLength(500)]],
      }),
      units: signal<ProductUnits | undefined>(undefined),
      available: signal<number | undefined>(undefined),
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

  /** The unit's size and what is available, as a hint under the unit. */
  protected hintOf(line: Line): string | undefined {
    const product = line.units();
    if (!product) {
      return undefined;
    }
    const unitId = line.form.controls.unitId.value;
    const factor = product.units.find((other) => other.unit.id === unitId)?.factor;
    const parts = factor ? [`1 = ${+factor} ${product.baseUnit.code}`] : [];
    const available = line.available();
    if (available !== undefined) {
      parts.push(`${+available} ${product.baseUnit.code} available`);
    }
    return parts.join(', ') || undefined;
  }

  protected async submit(): Promise<void> {
    if (this.form.invalid || this.state.busy()) {
      this.form.markAllAsTouched();
      return;
    }
    const value = this.form.getRawValue();
    const changes = {
      customerId: value.customerId,
      warehouseId: value.warehouseId,
      deliveryAddressId: value.deliveryAddressId || null,
      requestedOn: value.requestedOn || null,
      customerReference: value.customerReference,
      note: value.note,
      lines: value.lines.map((line) => ({
        productId: picked(line.product)!.id,
        unitId: line.unitId,
        quantity: line.quantity.trim(),
        note: line.note,
      })),
    };
    const id = this.id();
    await this.state.run(async () => {
      const saved = id
        ? await this.api.updateOrder(id, changes)
        : await this.api.createOrder(changes);
      await this.router.navigate([ORDERS_URL, saved.id]);
    });
  }

  private async start(id: string | undefined): Promise<void> {
    this.form.controls.lines.clear();
    this.lines.set([]);
    if (!id) {
      this.addLine();
    }
    await this.state.run(async () => {
      const existing = id ? await this.api.order(id) : undefined;
      if (existing) {
        await this.fill(existing);
      } else {
        // With only one warehouse there is nothing to choose.
        const warehouses = await this.api.warehouses.find('');
        if (warehouses.totalItems === 1 && !this.form.controls.warehouseId.value) {
          this.onlyWarehouse.set(warehouses.items[0]);
          this.form.controls.warehouseId.setValue(warehouses.items[0].id);
        }
      }
    });
  }

  private async fill(existing: Order): Promise<void> {
    this.editing.set(existing);
    this.form.patchValue(
      {
        customerId: existing.customer.id,
        warehouseId: existing.warehouse.id,
        requestedOn: existing.requestedOn ?? '',
        customerReference: existing.customerReference ?? '',
        note: existing.note ?? '',
      },
      { emitEvent: false },
    );
    await this.loadAddresses(existing.customer.id, this.matching(existing));
    for (const existingLine of existing.lines) {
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
        note: existingLine.note ?? '',
      });
    }
  }

  /** The order keeps a copy, so the address is found again by its text. */
  private matching(order: Order): string {
    return order.address
      ? `${order.address.label}|${order.address.line1}|${order.address.city}`
      : '';
  }

  private async loadAddresses(customerId: string, keep: string): Promise<void> {
    this.addresses.set([]);
    this.form.controls.deliveryAddressId.setValue('');
    if (!customerId) {
      return;
    }
    try {
      const customer = await this.customersApi.customer(customerId);
      if (this.form.controls.customerId.value !== customerId) {
        return;
      }
      this.addresses.set(customer.addresses);
      const kept = customer.addresses.find(
        (address) => `${address.label}|${address.line1}|${address.city}` === keep,
      );
      const chosen = kept ?? customer.addresses.find((address) => address.defaultAddress);
      this.form.controls.deliveryAddressId.setValue(chosen?.id ?? '');
    } catch {
      // Without the addresses, the customer's default is used.
    }
  }

  private async loadUnits(line: Line, id: string | undefined): Promise<void> {
    if (line.units()?.id === id) {
      return;
    }
    const keep = line.form.controls.unitId.value;
    line.units.set(undefined);
    line.available.set(undefined);
    if (!id) {
      line.form.controls.unitId.setValue('');
      return;
    }
    try {
      const product = await this.api.productUnits(id);
      if (picked(line.form.controls.product.value)?.id !== id) {
        return;
      }
      line.units.set(product);
      const choices = [product.baseUnit.id, ...product.units.map((other) => other.unit.id)];
      line.form.controls.unitId.setValue(choices.includes(keep) ? keep : product.baseUnit.id);
      await this.loadAvailable(line);
    } catch {
      line.form.controls.unitId.setValue(keep);
    }
  }

  private async loadAvailable(line: Line): Promise<void> {
    const productId = picked(line.form.controls.product.value)?.id;
    const warehouseId = this.form.controls.warehouseId.value;
    line.available.set(undefined);
    if (!productId || !warehouseId) {
      return;
    }
    try {
      const [found] = await this.api.availability(warehouseId, [productId]);
      if (
        found &&
        picked(line.form.controls.product.value)?.id === productId &&
        this.form.controls.warehouseId.value === warehouseId
      ) {
        line.available.set(found.available);
      }
    } catch {
      // The hint is left out.
    }
  }
}
