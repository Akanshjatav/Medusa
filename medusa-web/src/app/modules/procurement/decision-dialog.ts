import { Component, inject } from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';

export interface DecisionDialogData {
  readonly title: string;
  readonly message: string;
  readonly action: string;
  /** A rejection must say why; an approval may. */
  readonly noteRequired: boolean;
}

/** Approves or rejects. Closes with the note, empty when none was given, or undefined. */
@Component({
  imports: [
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    ReactiveFormsModule,
  ],
  selector: 'app-decision-dialog',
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
    <h2 mat-dialog-title>{{ data.title }}</h2>
    <mat-dialog-content>
      <p>{{ data.message }}</p>
      <mat-form-field appearance="outline">
        <mat-label>{{ data.noteRequired ? 'Reason' : 'Note (optional)' }}</mat-label>
        <textarea matInput rows="3" [formControl]="note"></textarea>
        <mat-error>{{
          data.noteRequired
            ? 'Say why, in at most 2000 characters.'
            : 'Use at most 2000 characters.'
        }}</mat-error>
      </mat-form-field>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button matButton type="button" mat-dialog-close>Cancel</button>
      <button matButton="filled" type="button" (click)="agree()">{{ data.action }}</button>
    </mat-dialog-actions>
  `,
})
export class DecisionDialog {
  private readonly dialog = inject<MatDialogRef<DecisionDialog, string>>(MatDialogRef);
  protected readonly data = inject<DecisionDialogData>(MAT_DIALOG_DATA);
  protected readonly note = new FormControl('', {
    nonNullable: true,
    validators: [
      Validators.maxLength(2000),
      ...(this.data.noteRequired ? [Validators.required, Validators.pattern(/\S/)] : []),
    ],
  });

  protected agree(): void {
    this.note.markAsTouched();
    if (this.note.valid) {
      this.dialog.close(this.note.value.trim());
    }
  }
}
