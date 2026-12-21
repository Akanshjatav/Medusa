import { Component, inject } from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { ConfirmDialogData } from '../../core/ui/confirm-dialog';

export interface ReasonDialogData extends ConfirmDialogData {
  /** 2000 unless given. */
  readonly maxLength?: number;
}

/** Asks before an action that must be explained. Closes with the reason when the user agrees. */
@Component({
  imports: [
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    ReactiveFormsModule,
  ],
  selector: 'app-reason-dialog',
  styles: `
    p {
      margin: 0 0 1.25rem;
    }
    mat-form-field {
      width: 100%;
    }
  `,
  template: `
    <h2 mat-dialog-title>{{ data.title }}</h2>
    <mat-dialog-content>
      <p>{{ data.message }}</p>
      <mat-form-field appearance="outline">
        <mat-label>Reason</mat-label>
        <textarea matInput rows="3" [formControl]="reason"></textarea>
        <mat-error>Enter a reason of at most {{ maxLength }} characters.</mat-error>
      </mat-form-field>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button matButton type="button" mat-dialog-close>Cancel</button>
      <button matButton="filled" type="button" (click)="agree()">{{ data.action }}</button>
    </mat-dialog-actions>
  `,
})
export class ReasonDialog {
  private readonly dialog = inject<MatDialogRef<ReasonDialog, string>>(MatDialogRef);
  protected readonly data = inject<ReasonDialogData>(MAT_DIALOG_DATA);
  protected readonly maxLength = this.data.maxLength ?? 2000;
  protected readonly reason = new FormControl('', {
    nonNullable: true,
    validators: [
      Validators.required,
      Validators.pattern(/\S/),
      Validators.maxLength(this.maxLength),
    ],
  });

  protected agree(): void {
    this.reason.markAsTouched();
    if (this.reason.valid) {
      this.dialog.close(this.reason.value.trim());
    }
  }
}
