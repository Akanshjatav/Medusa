import { DatePipe, DecimalPipe } from '@angular/common';
import {
  Component,
  computed,
  effect,
  inject,
  input,
  OnInit,
  signal,
  untracked,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { FormControl } from '@angular/forms';
import { MatTableModule } from '@angular/material/table';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { ActionState } from '../../core/ui/action-state';
import { Choice, ChoiceField } from '../../core/ui/choice-field';
import { listParams, toText } from '../../core/ui/list-query';
import { PageHeader } from '../../core/ui/page-header';
import {
  MANAGE_PLANNING,
  PlanningApi,
  PLANS_URL,
  PRODUCT_URL,
  Reordered,
  REQUEST_PURCHASES,
  REQUISITION_URL,
  Suggestion,
  Suggestions,
} from './planning-api';

/**
 * What to reorder in a warehouse, worked out now from its stock, open purchase orders and
 * requisitions. The chosen suggestions become one draft purchase requisition.
 */
@Component({
  imports: [
    DatePipe,
    DecimalPipe,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    ChoiceField,
    MatTableModule,
    PageHeader,
    RouterLink,
  ],
  selector: 'app-reorder-suggestions',
  styles: `
    .filter {
      width: 16rem;
    }
    .amount {
      text-align: end;
    }
    .made {
      margin: 0;
      padding: 0.75rem 1rem;
      background: var(--mds-accent-soft);
    }
  `,
  templateUrl: './suggestions.html',
})
export class ReorderSuggestions implements OnInit {
  private readonly api = inject(PlanningApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  /** From the address: a warehouse's ID. The first warehouse when left out. */
  readonly warehouse = input('', { transform: toText });

  protected readonly productUrl = PRODUCT_URL;
  protected readonly plansUrl = PLANS_URL;
  protected readonly requisitionUrl = REQUISITION_URL;
  protected readonly mayReorder =
    inject(AuthService).hasPermission(MANAGE_PLANNING) &&
    inject(AuthService).hasPermission(REQUEST_PURCHASES);
  protected readonly columns = [
    'pick',
    'product',
    'available',
    'onOrder',
    'requested',
    'projected',
    'reorderPoint',
    'maximum',
    'quantity',
    'neededBy',
  ];
  protected readonly warehouses = this.api.warehouses;
  protected readonly warehouseChoice = new FormControl('', { nonNullable: true });
  /** Shown until a warehouse is chosen; empty when there is none. */
  protected readonly first = signal<Choice | null>(null);
  protected readonly suggestions = signal<Suggestions | undefined>(undefined);
  /** Products not to order this time. */
  protected readonly skipped = signal<ReadonlySet<string>>(new Set());
  protected readonly made = signal<Reordered | undefined>(undefined);
  protected readonly state = new ActionState();
  protected readonly chosen = computed(() =>
    (this.suggestions()?.items ?? []).filter((item) => !this.skipped().has(item.product.id)),
  );
  private readonly shown = computed(() => this.warehouse() || this.first()?.id || '');

  constructor() {
    effect(() => {
      const warehouse = this.shown();
      untracked(() => {
        this.warehouseChoice.setValue(warehouse);
        this.made.set(undefined);
        if (warehouse) {
          void this.load(warehouse);
        }
      });
    });
  }

  ngOnInit(): void {
    void this.state.run(async () =>
      this.first.set((await this.api.warehouses.find('')).items[0] ?? null),
    );
  }

  protected selected(): string {
    return this.shown();
  }

  protected picked(item: Suggestion): boolean {
    return !this.skipped().has(item.product.id);
  }

  protected pick(item: Suggestion, on: boolean): void {
    this.skipped.update((current) => {
      const next = new Set(current);
      if (on) {
        next.delete(item.product.id);
      } else {
        next.add(item.product.id);
      }
      return next;
    });
  }

  protected pickAll(on: boolean): void {
    this.skipped.set(
      on ? new Set() : new Set((this.suggestions()?.items ?? []).map((item) => item.product.id)),
    );
  }

  protected show(warehouse: string): void {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: listParams({ warehouse }),
      queryParamsHandling: 'merge',
    });
  }

  protected async reorder(): Promise<void> {
    const warehouse = this.shown();
    const productIds = this.chosen().map((item) => item.product.id);
    if (!warehouse || !productIds.length) {
      return;
    }
    const done = await this.state.run(async () =>
      this.made.set(await this.api.reorder(warehouse, productIds, '')),
    );
    if (done) {
      await this.load(warehouse, true);
    }
  }

  private async load(warehouse: string, keepMade = false): Promise<void> {
    const made = this.made();
    this.skipped.set(new Set());
    await this.state.run(async () => this.suggestions.set(await this.api.suggestions(warehouse)));
    if (keepMade) {
      this.made.set(made);
    }
  }
}
