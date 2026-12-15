import { Component, inject } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { Router, RouterLink } from '@angular/router';
import { ActionState } from '../../core/ui/action-state';
import { PageHeader } from '../../core/ui/page-header';
import { UserApi } from './user-api';
import { UserPageState } from './user-detail';

/** Creates a user and then opens it. The rules match CreateUserRequest in the backend. */
@Component({
  imports: [
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    PageHeader,
    ReactiveFormsModule,
    RouterLink,
  ],
  selector: 'app-new-user',
  templateUrl: './new-user.html',
})
export class NewUser {
  private readonly api = inject(UserApi);
  private readonly router = inject(Router);

  protected readonly state = new ActionState();
  protected readonly form = inject(NonNullableFormBuilder).group({
    username: ['', [Validators.required, Validators.pattern(/^[A-Za-z0-9._-]{3,100}$/)]],
    email: ['', [Validators.required, Validators.email, Validators.maxLength(254)]],
    password: ['', [Validators.required, Validators.minLength(12), Validators.maxLength(72)]],
  });

  protected async submit(): Promise<void> {
    if (this.form.invalid || this.state.busy()) {
      this.form.markAllAsTouched();
      return;
    }
    await this.state.run(async () => {
      const user = await this.api.create(this.form.getRawValue());
      const state: UserPageState = { offerRoles: true };
      await this.router.navigate(['/admin/users', user.id], { state });
    });
  }
}
