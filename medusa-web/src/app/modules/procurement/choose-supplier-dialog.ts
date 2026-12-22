import { Component, inject, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { ActionState } from '../../core/ui/action-state';
import { Order, ProcurementApi, Reference } from './procurement-api';

export interface ChooseSupplierData {
  readonly requisitionId: string;
  readonly number: string;
}

/** Makes a draft purchase order of an approved requisition. Closes with the order. */
@Component({
  imports: [
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatSelectModule,
    ReactiveFormsModule,
  ],
  selector: 'app-choose-supplier-dialog',
  styles: `
    p {
      margin: 0 0 1.25rem;
    }
    mat-form-field {
      width: 100%;
      min-width: min(28rem, 80vw);
    }
  `,
  template: `
    <h2 mat-dialog-title>Make a purchase order of {{ data.number }}</h2>
    <mat-dialog-content>
      <p>
        The order starts as a draft with the requisition's products. Add prices before submitting
        it.
      </p>
      <mat-form-field appearance="outline">
        <mat-label>Supplier</mat-label>
        <mat-select [formControl]="supplier">
          @for (option of suppliers(); track option.id) {
            <mat-option [value]="option.id">{{ option.code }} · {{ option.name }}</mat-option>
          }
        </mat-select>
        <mat-error>Choose a supplier.</mat-error>
      </mat-form-field>
      <p class="error" role="alert">{{ state.error() }}</p>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button matButton type="button" mat-dialog-close>Cancel</button>
      <button matButton="filled" type="button" [disabled]="state.busy()" (click)="make()">
        Make purchase order
      </button>
    </mat-dialog-actions>
  `,
})
export class ChooseSupplierDialog {
  private readonly api = inject(ProcurementApi);
  private readonly dialog = inject<MatDialogRef<ChooseSupplierDialog, Order>>(MatDialogRef);
  protected readonly data = inject<ChooseSupplierData>(MAT_DIALOG_DATA);
  protected readonly suppliers = signal<readonly Reference[]>([]);
  protected readonly state = new ActionState();
  protected readonly supplier = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required],
  });

  constructor() {
    void this.state.run(async () => this.suppliers.set(await this.api.supplierOptions()));
  }

  protected async make(): Promise<void> {
    this.supplier.markAsTouched();
    if (this.supplier.invalid || this.state.busy()) {
      return;
    }
    await this.state.run(async () =>
      this.dialog.close(
        await this.api.orderRequisition(this.data.requisitionId, this.supplier.value),
      ),
    );
  }
}
