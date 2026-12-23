import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatTableModule } from '@angular/material/table';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { ActionState } from '../../core/ui/action-state';
import { PageHeader } from '../../core/ui/page-header';
import {
  DECIDE_INSPECTIONS,
  Decision,
  DecisionAction,
  DecisionLine,
  FROM_RETURN,
  Inspection,
  InspectionLine,
  INSPECTIONS_URL,
  newActionKey,
  PRODUCT_URL,
  QualityApi,
  RECEIPT_URL,
  RETURN_URL,
  Stage,
  STOCK_DOCUMENT_URL,
} from './quality-api';
import { QualityStatus, sourceLabel } from './quality-status';

/** Goods of one line in one stage, and what may be done with them from there. */
interface Row {
  readonly line: InspectionLine;
  readonly stage: Stage;
  readonly quantity: number;
  readonly actions: readonly DecisionAction[];
}

const ACTION_WORDS: Record<DecisionAction, string> = {
  RELEASE: 'Released',
  BLOCK: 'Blocked',
  SCRAP: 'Scrapped',
};

/**
 * An inspection. Goods waiting can be released, blocked or scrapped; blocked goods can still be
 * released or scrapped. One save sends all quantities typed in, with one reason.
 */
@Component({
  imports: [
    DatePipe,
    DecimalPipe,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatTableModule,
    PageHeader,
    QualityStatus,
    RouterLink,
  ],
  selector: 'app-inspection-detail',
  styles: `
    .section-title {
      margin: 0;
      font-size: 1rem;
    }
    .amount {
      text-align: end;
    }
    .entry {
      width: 6rem;
    }
    .note {
      width: min(36rem, 100%);
    }
    .save {
      display: flex;
      gap: 1rem;
      align-items: center;
      flex-wrap: wrap;
      padding: 1rem;
    }
  `,
  templateUrl: './inspection-detail.html',
})
export class InspectionDetail {
  private readonly api = inject(QualityApi);

  /** From the address. */
  readonly id = input.required<string>();

  protected readonly crumbs = [{ label: 'Inspections', url: INSPECTIONS_URL }];
  protected readonly productUrl = PRODUCT_URL;
  protected readonly stockDocumentUrl = STOCK_DOCUMENT_URL;
  protected readonly source = sourceLabel;
  protected readonly userId = inject(AuthService).user()?.id;
  protected readonly mayDecide = inject(AuthService).hasPermission(DECIDE_INSPECTIONS);
  protected readonly inspection = signal<Inspection | undefined>(undefined);
  protected readonly lineColumns = [
    'line',
    'product',
    'quantity',
    'waiting',
    'blocked',
    'released',
    'scrapped',
  ];
  protected readonly decideColumns = [
    'line',
    'product',
    'stage',
    'available',
    'RELEASE',
    'BLOCK',
    'SCRAP',
  ];
  protected readonly historyColumns = [
    'decidedAt',
    'product',
    'what',
    'quantity',
    'note',
    'document',
  ];
  protected readonly state = new ActionState();
  /** Quantities typed in, by line, stage and action. */
  protected readonly entered = signal<Readonly<Record<string, string>>>({});
  protected readonly note = signal('');
  protected readonly problem = signal('');
  protected readonly saved = signal('');
  /** Sent again while the same decisions are retried, so they are applied once. */
  private key = newActionKey();

  protected readonly rows = computed<readonly Row[]>(() =>
    (this.inspection()?.lines ?? []).flatMap((line) => [
      ...(+line.waiting > 0
        ? [
            {
              line,
              stage: 'WAITING' as const,
              quantity: +line.waiting,
              actions: ['RELEASE', 'BLOCK', 'SCRAP'] as const,
            },
          ]
        : []),
      ...(+line.blocked > 0
        ? [
            {
              line,
              stage: 'BLOCKED' as const,
              quantity: +line.blocked,
              actions: ['RELEASE', 'SCRAP'] as const,
            },
          ]
        : []),
    ]),
  );

  constructor() {
    effect(() => {
      const id = this.id();
      untracked(() => void this.load(id));
    });
  }

  protected sourceUrl(inspection: Inspection): string {
    return inspection.source === FROM_RETURN ? RETURN_URL : RECEIPT_URL;
  }

  protected who(id: string | null): string {
    return id === this.userId ? 'you' : 'another user';
  }

  protected words(decision: Decision): string {
    return ACTION_WORDS[decision.action];
  }

  protected productOf(inspection: Inspection, lineId: string): string {
    const line = inspection.lines.find((candidate) => candidate.id === lineId);
    return line?.product.code ?? 'A product that is no longer available';
  }

  protected value(row: Row, action: DecisionAction): string {
    return this.entered()[this.slot(row, action)] ?? '';
  }

  protected type(row: Row, action: DecisionAction, value: string): void {
    this.entered.update((current) => ({ ...current, [this.slot(row, action)]: value }));
    this.changed();
  }

  protected typeNote(value: string): void {
    this.note.set(value);
    this.changed();
  }

  protected async save(inspection: Inspection): Promise<void> {
    this.saved.set('');
    const lines = this.decisions();
    if (!lines) {
      return;
    }
    const note = this.note().trim();
    if (lines.some((line) => line.action !== 'RELEASE') && !note) {
      this.problem.set('Say why goods are blocked or scrapped.');
      return;
    }
    if (note.length > 500) {
      this.problem.set('Use at most 500 characters for the reason.');
      return;
    }
    const done = await this.state.run(async () =>
      this.inspection.set(await this.api.decide(inspection.id, this.key, lines, note)),
    );
    if (done) {
      this.entered.set({});
      this.note.set('');
      this.key = newActionKey();
      this.saved.set(`Saved ${lines.length} ${lines.length === 1 ? 'decision' : 'decisions'}.`);
    }
  }

  /** The decisions typed in, or undefined with the problem shown. */
  private decisions(): DecisionLine[] | undefined {
    const lines: DecisionLine[] = [];
    for (const row of this.rows()) {
      let total = 0;
      for (const action of row.actions) {
        const text = this.value(row, action).trim();
        if (!text) {
          continue;
        }
        const quantity = Number(text);
        if (!Number.isFinite(quantity) || quantity < 0) {
          this.problem.set(
            `Enter a quantity of 0 or more for ${row.line.product.code ?? 'line ' + row.line.lineNumber}.`,
          );
          return undefined;
        }
        if (quantity > 0) {
          total += quantity;
          lines.push({ lineId: row.line.id, from: row.stage, action, quantity });
        }
      }
      if (total > row.quantity) {
        const what = row.stage === 'WAITING' ? 'waiting' : 'blocked';
        this.problem.set(
          `Line ${row.line.lineNumber} has only ${row.quantity} ${row.line.unit.code} ${what}.`,
        );
        return undefined;
      }
    }
    if (!lines.length) {
      this.problem.set('Enter a quantity to release, block or scrap.');
      return undefined;
    }
    this.problem.set('');
    return lines;
  }

  private changed(): void {
    this.problem.set('');
    this.saved.set('');
    this.key = newActionKey();
  }

  private slot(row: Row, action: DecisionAction): string {
    return `${row.line.id}:${row.stage}:${action}`;
  }

  private async load(id: string): Promise<void> {
    this.inspection.set(undefined);
    await this.state.run(async () => this.inspection.set(await this.api.inspection(id)));
  }
}
