import { Component, inject } from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';

export interface DecisionDialogData {
  readonly reference: string;
  readonly step: string;
  readonly decision: 'APPROVE' | 'REJECT';
}

/** Asks for the comment of a decision; a rejection needs one. Closes with it, or undefined. */
@Component({
  imports: [
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    ReactiveFormsModule,
  ],
  selector: 'app-workflow-decision-dialog',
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
    <h2 mat-dialog-title>{{ reject ? 'Reject' : 'Approve' }} {{ data.reference }}?</h2>
    <mat-dialog-content>
      <p>
        Step {{ data.step }}.
        {{
          reject ? 'The approval ends as rejected, and the person who asked sees your reason.' : ''
        }}
      </p>
      <mat-form-field appearance="outline">
        <mat-label>{{ reject ? 'Reason' : 'Comment (optional)' }}</mat-label>
        <textarea matInput rows="3" [formControl]="comment"></textarea>
        <mat-error>{{
          reject ? 'Say why, in at most 1000 characters.' : 'Use at most 1000 characters.'
        }}</mat-error>
      </mat-form-field>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button matButton type="button" mat-dialog-close>Cancel</button>
      <button matButton="filled" type="button" (click)="agree()">
        {{ reject ? 'Reject' : 'Approve' }}
      </button>
    </mat-dialog-actions>
  `,
})
export class DecisionDialog {
  private readonly dialog = inject<MatDialogRef<DecisionDialog, string>>(MatDialogRef);
  protected readonly data = inject<DecisionDialogData>(MAT_DIALOG_DATA);
  protected readonly reject = this.data.decision === 'REJECT';
  protected readonly comment = new FormControl('', {
    nonNullable: true,
    validators: [
      Validators.maxLength(1000),
      ...(this.reject ? [Validators.required, Validators.pattern(/\S/)] : []),
    ],
  });

  protected agree(): void {
    this.comment.markAsTouched();
    if (this.comment.valid) {
      this.dialog.close(this.comment.value.trim());
    }
  }
}
