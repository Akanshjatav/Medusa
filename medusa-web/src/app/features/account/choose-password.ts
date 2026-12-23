import { Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { Router } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { APP_CONFIG } from '../../core/config/app-config';
import { PasswordForm } from './password-form';

/**
 * After an administrator set a temporary password, or for the first administrator: nothing else
 * works until the user chooses their own.
 */
@Component({
  imports: [MatButtonModule, PasswordForm],
  selector: 'app-choose-password',
  styleUrl: '../login/login.scss',
  template: `
    <div class="frame">
      <section class="intro" aria-hidden="true">
        <div class="brand"><span class="mark">M</span>MEDUSA</div>
        <p class="headline">Choose your own password.</p>
        <p class="note">The one you logged in with was temporary.</p>
      </section>
      <main>
        <div class="panel">
          <h1>Choose a new password</h1>
          <p class="instance">{{ instanceName }}, as {{ auth.user()?.username }}</p>
          <app-password-form currentLabel="Temporary password" (changed)="continue()" />
          <button matButton type="button" (click)="logout()">Log out</button>
        </div>
      </main>
    </div>
  `,
})
export class ChoosePassword {
  private readonly router = inject(Router);

  protected readonly auth = inject(AuthService);
  protected readonly instanceName = inject(APP_CONFIG).instanceName;

  protected continue(): Promise<boolean> {
    return this.router.navigateByUrl('/');
  }

  protected logout(): Promise<boolean> {
    this.auth.logout();
    return this.router.navigateByUrl('/login');
  }
}
