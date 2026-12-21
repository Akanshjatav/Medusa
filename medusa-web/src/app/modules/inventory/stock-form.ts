import { DecimalPipe } from '@angular/common';
import {
  Component,
  computed,
  DestroyRef,
  inject,
  input,
  OnInit,
  signal,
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
import { Icon } from '../../core/ui/icon';
import { PageHeader } from '../../core/ui/page-header';
import { InventoryApi, Product, UnitReference, WarehouseReference } from './inventory-api';
import {
  PickedProduct,
  pickedProduct,
  ProductControl,
  ProductPicker,
  productRequired,
} from './product-picker';
import {
  ADJUST_STOCK,
  ISSUE_STOCK,
  newActionKey,
  RECEIVE_STOCK,
  STOCK_DOCUMENTS_URL,
  STOCK_URL,
  StockApi,
  StockCommand,
  StockDirection,
} from './stock-api';

const COMMANDS: Record<StockCommand, { title: string; permission: string }> = {
  receive: { title: 'Receive stock', permission: RECEIVE_STOCK },
  issue: { title: 'Issue stock', permission: ISSUE_STOCK },
  adjust: { title: 'Adjust stock', permission: ADJUST_STOCK },
};

/** Above zero, up to 15 digits and 4 decimals; the backend checks it against the unit. */
const QUANTITY = /^\s*(?!0*(\.0*)?\s*$)\d{1,15}(\.\d{1,4})?\s*$/;
/** NewStockDocument.MAX_LINES in the backend. */
const MAX_LINES = 200;

interface Line {
  readonly form: FormGroup<{
    product: ProductControl;
    unitId: FormControl<string>;
    quantity: FormControl<string>;
    direction: FormControl<StockDirection>;
  }>;
  /** The chosen product with its units, once loaded. */
  readonly product: WritableSignal<Product | undefined>;
}

/**
 * Receives, issues or adjusts stock, or saves that as a draft, and opens the document. The rules
 * match StockMoveRequest and StockAdjustmentRequest in the backend.
 */
@Component({
  imports: [
    DecimalPipe,
    Icon,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    PageHeader,
    ProductPicker,
    ReactiveFormsModule,
    RouterLink,
  ],
  selector: 'app-stock-form',
  styles: `
    .form-page {
      max-width: 56rem;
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
    .line app-product-picker {
      flex: 3 1 16rem;
    }
    .line mat-form-field {
      flex: 1 1 6.5rem;
      min-width: 0;
    }
    .line button {
      margin-top: 0.5rem;
    }
  `,
  templateUrl: './stock-form.html',
})
export class StockForm implements OnInit {
  private readonly stock = inject(StockApi);
  private readonly api = inject(InventoryApi);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly builder = inject(NonNullableFormBuilder);
  private readonly destroyed = inject(DestroyRef);

  /** From the route. */
  readonly command = input.required<StockCommand>();

  /**
   * One key for as long as the form is open. If an answer got lost, sending again cannot move
   * stock twice, not even with changed content: the backend refuses that. A refused attempt
   * leaves the key free, so correcting a mistake works.
   */
  private readonly key = newActionKey();

  protected readonly stockUrl = STOCK_URL;
  protected readonly crumbs = [{ label: 'Stock', url: STOCK_URL }];
  protected readonly maxLines = MAX_LINES;
  protected readonly title = computed(() => COMMANDS[this.command()].title);
  protected readonly allowed = computed(() =>
    this.auth.hasPermission(COMMANDS[this.command()].permission),
  );
  protected readonly adjusting = computed(() => this.command() === 'adjust');
  /** Undefined when the user may not read warehouses. */
  protected readonly warehouses = signal<readonly WarehouseReference[] | undefined>([]);
  protected readonly state = new ActionState();
  protected readonly lines = signal<readonly Line[]>([]);
  protected readonly form = this.builder.group({
    warehouseId: ['', [Validators.required]],
    reference: ['', [Validators.maxLength(100)]],
    note: ['', [Validators.maxLength(2000)]],
    lines: this.builder.array<Line['form']>([]),
  });

  constructor() {
    this.addLine();
    void this.api.activeWarehouses().then((found) => this.warehouses.set(found));
  }

  ngOnInit(): void {
    if (this.adjusting()) {
      this.form.controls.note.addValidators([Validators.required, Validators.pattern(/\S/)]);
      this.form.controls.note.updateValueAndValidity();
    }
  }

  protected addLine(): void {
    const line: Line = {
      form: this.builder.group({
        product: new FormControl<PickedProduct | string | null>(null, productRequired),
        unitId: ['', [Validators.required]],
        quantity: ['', [Validators.required, Validators.pattern(QUANTITY)]],
        direction: this.builder.control<StockDirection>('IN'),
      }),
      product: signal<Product | undefined>(undefined),
    };
    line.form.controls.product.valueChanges
      .pipe(takeUntilDestroyed(this.destroyed))
      .subscribe((value) => void this.loadUnits(line, pickedProduct(value)?.id));
    this.form.controls.lines.push(line.form);
    this.lines.update((lines) => [...lines, line]);
  }

  protected removeLine(index: number): void {
    this.form.controls.lines.removeAt(index);
    this.lines.update((lines) => lines.filter((_, other) => other !== index));
  }

  protected unitsOf(line: Line): readonly UnitReference[] {
    const product = line.product();
    return product ? [product.baseUnit, ...product.units.map((other) => other.unit)] : [];
  }

  /** The quantity in base units, when it was entered in another unit. */
  protected inBaseUnits(line: Line): number | undefined {
    const { unitId, quantity } = line.form.getRawValue();
    const factor = line.product()?.units.find((other) => other.unit.id === unitId)?.factor;
    return factor && QUANTITY.test(quantity)
      ? Math.round(+quantity * +factor * 10_000) / 10_000
      : undefined;
  }

  protected async submit(draft: boolean): Promise<void> {
    if (this.form.invalid || this.state.busy()) {
      this.form.markAllAsTouched();
      return;
    }
    const value = this.form.getRawValue();
    await this.state.run(async () => {
      const document = await this.stock.create(this.command(), this.key, {
        warehouseId: value.warehouseId,
        reference: value.reference,
        note: value.note,
        draft,
        lines: value.lines.map((line) => ({
          productId: pickedProduct(line.product)!.id,
          unitId: line.unitId,
          quantity: line.quantity.trim(),
          ...(this.adjusting() ? { direction: line.direction } : {}),
        })),
      });
      await this.router.navigate([STOCK_DOCUMENTS_URL, document.id]);
    });
  }

  private async loadUnits(line: Line, id: string | undefined): Promise<void> {
    if (line.product()?.id === id) {
      return;
    }
    line.product.set(undefined);
    line.form.controls.unitId.setValue('');
    if (id) {
      await this.state.run(async () => {
        const product = await this.api.product(id);
        if (pickedProduct(line.form.controls.product.value)?.id === id) {
          line.product.set(product);
          line.form.controls.unitId.setValue(product.baseUnit.id);
        }
      });
    }
  }
}
