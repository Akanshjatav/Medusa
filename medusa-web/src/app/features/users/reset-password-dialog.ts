import { Component, inject } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { ActionState } from '../../core/ui/action-state';
import { User, UserApi } from './user-api';

/** Sets a temporary password, which the user must replace at the next login. Closes with the user. */
@Component({
  imports: [
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    ReactiveFormsModule,
  ],
  selector: 'app-reset-password-dialog',
  styleUrl: './user-dialog.scss',
  template: `
    <h2 mat-dialog-title>Reset the password of {{ user.username }}</h2>
    <form [formGroup]="form" novalidate (keydown.enter)="$event.preventDefault(); save()">
      <mat-dialog-content>
        <p>
          They are logged out at once and must choose their own password when they next log in. Tell
          them the temporary one in person or by phone.
        </p>
        <mat-form-field appearance="outline">
          <mat-label>Temporary password</mat-label>
          <input matInput type="password" formControlName="password" autocomplete="new-password" />
          <mat-hint>12 to 72 characters.</mat-hint>
          <mat-error>Use 12 to 72 characters.</mat-error>
        </mat-form-field>
        <p class="error" role="alert">{{ state.error() }}</p>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>Cancel</button>
        <button matButton="filled" type="button" [disabled]="state.busy()" (click)="save()">
          Reset password
        </button>
      </mat-dialog-actions>
    </form>
  `,
})
export class ResetPasswordDialog {
  private readonly api = inject(UserApi);
  private readonly dialog = inject<MatDialogRef<ResetPasswordDialog, User>>(MatDialogRef);

  protected readonly user = inject<User>(MAT_DIALOG_DATA);
  protected readonly state = new ActionState();
  protected readonly form = inject(NonNullableFormBuilder).group({
    password: ['', [Validators.required, Validators.minLength(12), Validators.maxLength(72)]],
  });

  protected async save(): Promise<void> {
    if (this.form.invalid || this.state.busy()) {
      this.form.markAllAsTouched();
      return;
    }
    await this.state.run(async () => {
      this.dialog.close(
        await this.api.resetPassword(this.user.id, this.form.getRawValue().password),
      );
    });
  }
}
