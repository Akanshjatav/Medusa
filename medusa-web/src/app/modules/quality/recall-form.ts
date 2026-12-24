import { Component, inject, OnInit, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { Router, RouterLink } from '@angular/router';
import { ActionState } from '../../core/ui/action-state';
import { Choice, choiceLabel, ChoiceField } from '../../core/ui/choice-field';
import { Icon } from '../../core/ui/icon';
import { PageHeader } from '../../core/ui/page-header';
import { picked, productRequired, ProductControl, QualityProductField } from './product-field';
import { QualityApi, RECALLS_URL } from './quality-api';

/** Opens a recall: blocks the product's free stock in the chosen warehouses at once. */
@Component({
  imports: [
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    ChoiceField,
    Icon,
    PageHeader,
    QualityProductField,
    ReactiveFormsModule,
    RouterLink,
  ],
  selector: 'app-recall-form',
  styles: `
    form {
      display: grid;
      gap: 0.5rem;
      max-width: 40rem;
    }
    .dates {
      display: flex;
      gap: 1rem;
    }
    .dates mat-form-field {
      flex: 1;
    }
    .chosen {
      display: flex;
      flex-wrap: wrap;
      gap: 0.5rem;
      list-style: none;
      margin: -0.75rem 0 0.5rem;
      padding: 0;
    }
    .chosen li {
      align-items: center;
      background: var(--mds-accent-soft);
      border-radius: 999px;
      display: inline-flex;
      padding-left: 0.75rem;
    }
    mat-form-field {
      width: 100%;
    }
    .actions {
      display: flex;
      gap: 0.5rem;
    }
  `,
  template: `
    <app-page-header title="New recall" [crumbs]="crumbs" />
    <section class="panel">
      <form [formGroup]="form" (ngSubmit)="save()">
        <app-quality-product-field [control]="form.controls.product" />
        <div class="dates">
          <mat-form-field appearance="outline">
            <mat-label>Dispatched from</mat-label>
            <input matInput type="date" required formControlName="dispatchedFrom" />
            <mat-error>Enter the first dispatch date to look at.</mat-error>
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>Dispatched to</mat-label>
            <input matInput type="date" required formControlName="dispatchedTo" />
            <mat-error>Enter the last dispatch date to look at.</mat-error>
          </mat-form-field>
        </div>
        <app-choice-field
          label="Add a warehouse to block stock in"
          noun="warehouse"
          [control]="adding"
          [source]="warehouses"
          (picked)="add($event)"
        />
        <ul class="chosen" aria-label="Warehouses to block stock in">
          @for (warehouse of chosen(); track warehouse.id) {
            <li>
              {{ label(warehouse) }}
              <button
                matIconButton
                type="button"
                [attr.aria-label]="'Remove ' + warehouse.code"
                (click)="remove(warehouse)"
              >
                <app-icon name="close" />
              </button>
            </li>
          }
        </ul>
        @if (form.controls.warehouseIds.invalid && form.controls.warehouseIds.touched) {
          <p class="error" role="alert">Choose at least one warehouse.</p>
        }
        <mat-form-field appearance="outline">
          <mat-label>Reason</mat-label>
          <textarea matInput rows="3" required formControlName="reason"></textarea>
          <mat-error>Say why, in at most 500 characters.</mat-error>
        </mat-form-field>
        <p class="muted">
          Opening the recall blocks all free stock of the product in these warehouses. Stock already
          reserved for orders stays reserved.
        </p>
        <p class="error" role="alert">{{ problem() || state.error() }}</p>
        <div class="actions">
          <button matButton="filled" type="submit" [disabled]="state.busy()">Open recall</button>
          <a matButton="outlined" [routerLink]="crumbs[0].url">Cancel</a>
        </div>
      </form>
    </section>
  `,
})
export class RecallForm implements OnInit {
  private readonly api = inject(QualityApi);
  private readonly router = inject(Router);

  protected readonly crumbs = [{ label: 'Recalls', url: RECALLS_URL }];
  protected readonly warehouses = this.api.warehouses;
  protected readonly label = choiceLabel;
  /** The picker for the next warehouse; emptied after each one. */
  protected readonly adding = new FormControl('', { nonNullable: true });
  protected readonly chosen = signal<readonly Choice[]>([]);
  protected readonly problem = signal('');
  protected readonly state = new ActionState();
  protected readonly form = new FormGroup({
    product: new FormControl(null, [productRequired]) as ProductControl,
    dispatchedFrom: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    dispatchedTo: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    warehouseIds: new FormControl<string[]>([], {
      nonNullable: true,
      validators: [Validators.required],
    }),
    reason: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.pattern(/\S/), Validators.maxLength(500)],
    }),
  });

  ngOnInit(): void {
    // With only one warehouse, block stock there unless told otherwise.
    void this.state.run(async () => {
      const page = await this.api.warehouses.find('');
      if (page.totalItems === 1 && !this.chosen().length) {
        this.add(page.items[0]);
      }
    });
  }

  protected add(warehouse: Choice | null): void {
    if (warehouse && !this.chosen().some((chosen) => chosen.id === warehouse.id)) {
      this.chosen.update((chosen) => [...chosen, warehouse]);
      this.sync();
    }
    // Ready for the next one.
    setTimeout(() => this.adding.setValue(''));
  }

  protected remove(warehouse: Choice): void {
    this.chosen.update((chosen) => chosen.filter((other) => other.id !== warehouse.id));
    this.sync();
  }

  private sync(): void {
    const ids = this.chosen().map((warehouse) => warehouse.id);
    this.form.controls.warehouseIds.setValue(ids);
    this.form.controls.warehouseIds.markAsTouched();
  }

  protected async save(): Promise<void> {
    this.form.markAllAsTouched();
    this.problem.set('');
    const product = picked(this.form.controls.product.value);
    if (!product || this.form.invalid) {
      return;
    }
    const value = this.form.getRawValue();
    if (value.dispatchedTo < value.dispatchedFrom) {
      this.problem.set('The last dispatch date must not be before the first.');
      return;
    }
    await this.state.run(async () => {
      const recall = await this.api.openRecall({
        productId: product.id,
        dispatchedFrom: value.dispatchedFrom,
        dispatchedTo: value.dispatchedTo,
        reason: value.reason.trim(),
        warehouseIds: value.warehouseIds,
      });
      await this.router.navigate([RECALLS_URL, recall.id]);
    });
  }
}
