import { Component, inject } from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { ActionState } from '../../core/ui/action-state';
import { picked, productRequired, ProductControl, QualityProductField } from './product-field';
import { ProductRule, QualityApi } from './quality-api';

/** Marks a product to be inspected when it is received. Closes with the saved rule. */
@Component({
  imports: [
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    QualityProductField,
    ReactiveFormsModule,
  ],
  selector: 'app-rule-dialog',
  styles: `
    .fields {
      display: grid;
      gap: 0.5rem;
      min-width: min(28rem, 80vw);
    }
    mat-form-field {
      width: 100%;
    }
  `,
  template: `
    <h2 mat-dialog-title>Inspect a product on receipt</h2>
    <mat-dialog-content>
      <div class="fields">
        <app-quality-product-field [control]="product" />
        <mat-form-field appearance="outline">
          <mat-label>What to check (optional)</mat-label>
          <textarea matInput rows="3" [formControl]="note"></textarea>
          <mat-error>Use at most 500 characters.</mat-error>
        </mat-form-field>
        <p class="error" role="alert">{{ state.error() }}</p>
      </div>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button matButton type="button" mat-dialog-close>Cancel</button>
      <button matButton="filled" type="button" [disabled]="state.busy()" (click)="save()">
        Inspect on receipt
      </button>
    </mat-dialog-actions>
  `,
})
export class RuleDialog {
  private readonly api = inject(QualityApi);
  private readonly dialog = inject<MatDialogRef<RuleDialog, ProductRule>>(MatDialogRef);

  protected readonly product: ProductControl = new FormControl(null, [productRequired]);
  protected readonly note = new FormControl('', {
    nonNullable: true,
    validators: [Validators.maxLength(500)],
  });
  protected readonly state = new ActionState();

  protected async save(): Promise<void> {
    this.product.markAsTouched();
    this.note.markAsTouched();
    const product = picked(this.product.value);
    if (!product || this.note.invalid) {
      return;
    }
    const note = this.note.value.trim() || null;
    await this.state.run(async () =>
      this.dialog.close(await this.api.setRule(product.id, true, note)),
    );
  }
}
