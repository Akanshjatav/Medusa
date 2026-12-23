import { Component, signal } from '@angular/core';
import { PageHeader } from '../../core/ui/page-header';
import { PasswordForm } from './password-form';

/** Your own password, from the account menu. */
@Component({
  imports: [PageHeader, PasswordForm],
  selector: 'app-change-password',
  template: `
    <app-page-header title="Change password" />
    <section class="panel">
      <p class="muted note">
        When you change it, you are logged out everywhere else. This browser stays logged in.
      </p>
      @if (done()) {
        <p class="success" role="status">Your password has changed.</p>
      }
      <app-password-form (changed)="done.set(true)" />
    </section>
  `,
  styles: `
    .note {
      margin: 0 0 1rem;
    }
  `,
})
export class ChangePassword {
  protected readonly done = signal(false);
}
