import { Component, inject } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { ActionState } from '../../core/ui/action-state';
import { PlanningApi, Reference, StockPlan } from './planning-api';
import { picked, PlanningProductField, productRequired, ProductControl } from './product-field';

export interface PlanDialogData {
  readonly warehouses: readonly Reference[];
  /** Preselected for a new plan. */
  readonly warehouseId: string;
  /** The plan to change; a new one when left out. */
  readonly plan?: StockPlan;
}

const LEVEL = [Validators.required, Validators.min(0)];

/** Adds or changes a stock plan. Closes with the saved plan. */
@Component({
  imports: [
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    PlanningProductField,
    ReactiveFormsModule,
  ],
  selector: 'app-plan-dialog',
  styles: `
    .fields {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 0 1rem;
      min-width: min(30rem, 80vw);
    }
    .wide {
      grid-column: 1 / -1;
    }
    mat-form-field {
      width: 100%;
    }
  `,
  template: `
    <h2 mat-dialog-title>{{ title }}</h2>
    <mat-dialog-content>
      <form class="fields" [formGroup]="form">
        @if (data.plan) {
          <p class="wide">
            In {{ data.plan.warehouse.code }}, quantities in {{ data.plan.unit?.code }}.
          </p>
        } @else {
          <mat-form-field appearance="outline" class="wide">
            <mat-label>Warehouse</mat-label>
            <mat-select required formControlName="warehouseId">
              @for (warehouse of data.warehouses; track warehouse.id) {
                <mat-option [value]="warehouse.id"
                  >{{ warehouse.code }} · {{ warehouse.name }}</mat-option
                >
              }
            </mat-select>
            <mat-error>Choose a warehouse.</mat-error>
          </mat-form-field>
          <div class="wide">
            <app-planning-product-field [control]="form.controls.product" />
          </div>
          <p class="wide muted">Quantities are in the product's base unit.</p>
        }
        <mat-form-field appearance="outline">
          <mat-label>Minimum</mat-label>
          <input matInput type="number" min="0" step="any" required formControlName="minimum" />
          <mat-error>Enter 0 or more.</mat-error>
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>Reorder point</mat-label>
          <input
            matInput
            type="number"
            min="0"
            step="any"
            required
            formControlName="reorderPoint"
          />
          <mat-error>Enter 0 or more.</mat-error>
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>Maximum</mat-label>
          <input matInput type="number" min="0" step="any" required formControlName="maximum" />
          <mat-error>Enter 0 or more.</mat-error>
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>Lead time in days</mat-label>
          <input
            matInput
            type="number"
            min="0"
            max="365"
            step="1"
            required
            formControlName="leadTimeDays"
          />
          <mat-error>Enter whole days from 0 to 365.</mat-error>
        </mat-form-field>
      </form>
      <p class="error" role="alert">{{ problem || state.error() }}</p>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button matButton type="button" mat-dialog-close>Cancel</button>
      <button matButton="filled" type="button" [disabled]="state.busy()" (click)="save()">
        Save
      </button>
    </mat-dialog-actions>
  `,
})
export class PlanDialog {
  private readonly api = inject(PlanningApi);
  private readonly dialog = inject<MatDialogRef<PlanDialog, StockPlan>>(MatDialogRef);
  protected readonly data = inject<PlanDialogData>(MAT_DIALOG_DATA);

  protected readonly title = this.data.plan
    ? `Stock plan of ${this.data.plan.product.code}`
    : 'New stock plan';
  protected problem = '';
  protected readonly state = new ActionState();
  protected readonly form = new FormGroup({
    warehouseId: new FormControl(this.data.plan?.warehouse.id ?? this.data.warehouseId, {
      nonNullable: true,
      validators: [Validators.required],
    }),
    product: new FormControl(
      this.data.plan ? { id: this.data.plan.product.id, code: '', name: '' } : null,
      [productRequired],
    ) as ProductControl,
    minimum: new FormControl<number | null>(this.data.plan ? +this.data.plan.minimum : null, LEVEL),
    reorderPoint: new FormControl<number | null>(
      this.data.plan ? +this.data.plan.reorderPoint : null,
      LEVEL,
    ),
    maximum: new FormControl<number | null>(this.data.plan ? +this.data.plan.maximum : null, LEVEL),
    leadTimeDays: new FormControl<number | null>(this.data.plan?.leadTimeDays ?? 0, [
      Validators.required,
      Validators.min(0),
      Validators.max(365),
      Validators.pattern(/^\d+$/),
    ]),
  });

  protected async save(): Promise<void> {
    this.form.markAllAsTouched();
    this.problem = '';
    const product = picked(this.form.controls.product.value);
    if (!product || this.form.invalid) {
      return;
    }
    const value = this.form.getRawValue();
    const changes = {
      minimum: value.minimum!,
      reorderPoint: value.reorderPoint!,
      maximum: value.maximum!,
      leadTimeDays: value.leadTimeDays!,
    };
    if (changes.minimum > changes.reorderPoint) {
      this.problem = 'The minimum must not be above the reorder point.';
      return;
    }
    if (changes.reorderPoint >= changes.maximum) {
      this.problem = 'The maximum must be above the reorder point.';
      return;
    }
    await this.state.run(async () =>
      this.dialog.close(await this.api.setPlan(value.warehouseId, product.id, changes)),
    );
  }
}
