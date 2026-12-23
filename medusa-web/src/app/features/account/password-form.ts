import { Component, inject, input, output, viewChild } from '@angular/core';
import {
  AbstractControl,
  FormGroupDirective,
  NonNullableFormBuilder,
  ReactiveFormsModule,
  ValidationErrors,
  Validators,
} from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { AuthService } from '../../core/auth/auth.service';
import { ActionState } from '../../core/ui/action-state';

/**
 * Current password, new password twice. Changing it logs you out everywhere else; this browser gets
 * a new token. The rules match PasswordChangeRequest in the backend.
 */
@Component({
  imports: [MatButtonModule, MatFormFieldModule, MatInputModule, ReactiveFormsModule],
  selector: 'app-password-form',
  styles: `
    form {
      display: flex;
      flex-direction: column;
      gap: 0.75rem;
      max-width: 24rem;
    }
  `,
  template: `
    <form [formGroup]="form" (ngSubmit)="save()" novalidate>
      <mat-form-field appearance="outline" subscriptSizing="dynamic">
        <mat-label>{{ currentLabel() }}</mat-label>
        <input matInput type="password" formControlName="current" autocomplete="current-password" />
        <mat-error>Enter it.</mat-error>
      </mat-form-field>
      <mat-form-field appearance="outline" subscriptSizing="dynamic">
        <mat-label>New password</mat-label>
        <input matInput type="password" formControlName="next" autocomplete="new-password" />
        <mat-hint>12 to 72 characters.</mat-hint>
        <mat-error>Use 12 to 72 characters.</mat-error>
      </mat-form-field>
      <mat-form-field appearance="outline" subscriptSizing="dynamic">
        <mat-label>New password again</mat-label>
        <input matInput type="password" formControlName="again" autocomplete="new-password" />
        <mat-error>The two new passwords differ.</mat-error>
      </mat-form-field>
      <p class="error" role="alert">{{ state.error() }}</p>
      <div class="buttons">
        <button matButton="filled" type="submit" [disabled]="state.busy()">
          {{ state.busy() ? 'Saving…' : 'Change password' }}
        </button>
      </div>
    </form>
  `,
})
export class PasswordForm {
  private readonly auth = inject(AuthService);

  readonly currentLabel = input('Current password');
  /** After the password has changed. */
  readonly changed = output<void>();

  private readonly formDirective = viewChild.required(FormGroupDirective);

  protected readonly state = new ActionState();
  protected readonly form = inject(NonNullableFormBuilder).group({
    current: ['', [Validators.required, Validators.maxLength(200)]],
    next: ['', [Validators.required, Validators.minLength(12), Validators.maxLength(72)]],
    again: ['', [Validators.required, (control: AbstractControl) => this.same(control)]],
  });

  constructor() {
    this.form.controls.next.valueChanges.subscribe(() =>
      this.form.controls.again.updateValueAndValidity({ emitEvent: false }),
    );
  }

  protected async save(): Promise<void> {
    if (this.form.invalid || this.state.busy()) {
      this.form.markAllAsTouched();
      return;
    }
    const { current, next } = this.form.getRawValue();
    if (await this.state.run(() => this.auth.changePassword(current, next))) {
      // Also forgets that the form was submitted, so the empty fields show no errors.
      this.formDirective().resetForm();
      this.changed.emit();
    }
  }

  private same(control: AbstractControl): ValidationErrors | null {
    return this.form && control.value !== this.form.controls.next.value
      ? { different: true }
      : null;
  }
}
