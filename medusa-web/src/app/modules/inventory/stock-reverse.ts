import { DecimalPipe } from '@angular/common';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import {
  AbstractControl,
  FormControl,
  NonNullableFormBuilder,
  ReactiveFormsModule,
  ValidationErrors,
  Validators,
} from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatTableModule } from '@angular/material/table';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { ActionState } from '../../core/ui/action-state';
import { PageHeader } from '../../core/ui/page-header';
import {
  canBeReversed,
  documentTitle,
  leftToReverse,
  newActionKey,
  REVERSE_STOCK,
  STOCK_DOCUMENTS_URL,
  StockApi,
  StockDocument,
  StockDocumentLine,
  TYPE_LABELS,
} from './stock-api';

interface Row {
  readonly line: StockDocumentLine;
  /** In the base unit, like the quantity that is entered. */
  readonly left: number;
  readonly quantity: FormControl<string>;
}

/** What happened to the stock on a document of each type; a reversal cannot be reversed. */
const MOVED: Record<string, string> = {
  RECEIPT: 'Received',
  ISSUE: 'Issued',
  ADJUSTMENT: 'Adjusted',
};

/** Reverses a posted document, wholly or in part, and opens the reversal. */
@Component({
  imports: [
    DecimalPipe,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatTableModule,
    PageHeader,
    ReactiveFormsModule,
    RouterLink,
  ],
  selector: 'app-stock-reverse',
  styles: `
    .form-page {
      max-width: 56rem;
    }
    .intro {
      margin: 0 0 0.5rem;
    }
    .lines {
      overflow-x: auto;
    }
    .quantity {
      width: 11rem;
      margin: 0.5rem 0;
    }
    /* On a phone the quantity must be visible without scrolling; the document shows the rest. */
    @media (max-width: 600px) {
      .mat-column-moved {
        display: none;
      }
      .mat-mdc-cell,
      .mat-mdc-header-cell {
        padding: 0 0.5rem 0 0;
      }
      .quantity {
        width: 7.5rem;
      }
    }
  `,
  templateUrl: './stock-reverse.html',
})
export class StockReverse {
  private readonly api = inject(StockApi);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly builder = inject(NonNullableFormBuilder);

  /** From the address. */
  readonly id = input.required<string>();

  /** One key for as long as the page is open, for the reason given in StockForm. */
  private key = newActionKey();

  protected readonly columns = ['product', 'moved', 'left', 'quantity'];
  protected readonly moved = MOVED;
  protected readonly allowed = this.auth.hasPermission(REVERSE_STOCK);
  protected readonly document = signal<StockDocument | undefined>(undefined);
  protected readonly rows = signal<readonly Row[]>([]);
  protected readonly state = new ActionState();
  /** True after an attempt to reverse nothing at all. */
  protected readonly nothingChosen = signal(false);
  protected readonly reason = this.builder.control('', [
    Validators.required,
    Validators.pattern(/\S/),
    Validators.maxLength(2000),
  ]);
  private readonly quantities = this.builder.array<FormControl<string>>([]);
  protected readonly form = this.builder.group({
    reason: this.reason,
    quantities: this.quantities,
  });
  protected readonly documentUrl = computed(() => `${STOCK_DOCUMENTS_URL}/${this.id()}`);
  protected readonly title = computed(() => {
    const document = this.document();
    return document ? `Reverse ${TYPE_LABELS[document.type].toLowerCase()}` : 'Reverse';
  });
  protected readonly crumbs = computed(() => {
    const document = this.document();
    return [
      { label: 'Stock documents', url: STOCK_DOCUMENTS_URL },
      ...(document ? [{ label: documentTitle(document), url: this.documentUrl() }] : []),
    ];
  });
  protected readonly reversible = computed(() => {
    const document = this.document();
    return !!document && canBeReversed(document);
  });

  constructor() {
    effect(() => {
      const id = this.id();
      untracked(() => void this.load(id));
    });
  }

  protected async submit(): Promise<void> {
    if (this.state.busy()) {
      return;
    }
    this.form.markAllAsTouched();
    const valid = this.form.valid;
    const lines = this.rows()
      .map((row) => ({ lineNumber: row.line.lineNumber, quantity: row.quantity.value.trim() }))
      .filter((line) => +line.quantity > 0);
    this.nothingChosen.set(valid && lines.length === 0);
    if (!valid || lines.length === 0) {
      return;
    }
    await this.state.run(async () => {
      const reversal = await this.api.reverse(this.id(), this.key, this.reason.value.trim(), lines);
      await this.router.navigate([STOCK_DOCUMENTS_URL, reversal.id]);
    });
  }

  private async load(id: string): Promise<void> {
    this.document.set(undefined);
    this.rows.set([]);
    this.quantities.clear();
    this.key = newActionKey();
    if (!this.allowed) {
      return;
    }
    await this.state.run(async () => {
      const document = await this.api.document(id);
      this.rows.set(
        document.lines
          .map((line) => ({ line, left: leftToReverse(line) }))
          .filter(({ left }) => left > 0)
          .map(({ line, left }) => ({
            line,
            left,
            quantity: this.builder.control(String(left), [
              Validators.required,
              quantityUpTo(left, line.baseUnit.decimalPlaces),
            ]),
          })),
      );
      this.rows().forEach((row) => this.quantities.push(row.quantity));
      this.document.set(document);
    });
  }
}

/** Zero to {@code left}, with the decimals of the unit; the backend checks it again. */
function quantityUpTo(left: number, decimalPlaces: number) {
  const pattern = new RegExp(`^\\d{1,15}${decimalPlaces ? `(\\.\\d{1,${decimalPlaces}})?` : ''}$`);
  return (control: AbstractControl<string>): ValidationErrors | null => {
    const value = control.value.trim();
    return pattern.test(value) && +value <= left ? null : { quantity: true };
  };
}
