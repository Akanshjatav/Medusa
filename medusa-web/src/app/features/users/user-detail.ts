import { DatePipe } from '@angular/common';
import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { Router } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { Permissions } from '../../core/auth/permissions';
import { ActionState } from '../../core/ui/action-state';
import { ConfirmDialog, ConfirmDialogData } from '../../core/ui/confirm-dialog';
import { PageHeader } from '../../core/ui/page-header';
import { AssignRolesDialog } from './assign-roles-dialog';
import { ResetPasswordDialog } from './reset-password-dialog';
import { User, UserApi } from './user-api';

/** Set by the new-user page: a new user has no roles, so choosing them is the next step. */
export interface UserPageState {
  readonly offerRoles?: boolean;
}

/** One user of the organization, with the changes the logged-in user may make to it. */
@Component({
  imports: [DatePipe, MatButtonModule, PageHeader],
  selector: 'app-user-detail',
  templateUrl: './user-detail.html',
})
export class UserDetail {
  private readonly api = inject(UserApi);
  private readonly auth = inject(AuthService);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  private offerRoles = !!(
    this.router.currentNavigation()?.extras.state as UserPageState | undefined
  )?.offerRoles;

  /** From the address. */
  readonly id = input.required<string>();

  protected readonly crumbs = [{ label: 'Users', url: '/admin/users' }];
  protected readonly user = signal<User | undefined>(undefined);
  protected readonly state = new ActionState();
  protected readonly mayActivate = this.auth.hasPermission(Permissions.userActivate);
  protected readonly mayDeactivate = this.auth.hasPermission(Permissions.userDeactivate);
  protected readonly mayResetPassword = this.auth.hasPermission(Permissions.userResetPassword);
  protected readonly mayAssignRoles =
    this.auth.hasPermission(Permissions.userAssignRoles) &&
    this.auth.hasPermission(Permissions.roleRead);

  constructor() {
    effect(() => {
      const id = this.id();
      untracked(() => void this.load(id));
    });
  }

  protected isSelf(user: User): boolean {
    return user.id === this.auth.user()?.id;
  }

  protected async assignRoles(user: User): Promise<void> {
    const dialog = this.dialog.open<AssignRolesDialog, User, User>(AssignRolesDialog, {
      data: user,
      width: '28rem',
    });
    const changed = await firstValueFrom(dialog.afterClosed());
    if (!changed) {
      return;
    }
    this.user.set(changed);
  }

  protected async resetPassword(user: User): Promise<void> {
    const dialog = this.dialog.open<ResetPasswordDialog, User, User>(ResetPasswordDialog, {
      data: user,
      width: '28rem',
    });
    const changed = await firstValueFrom(dialog.afterClosed());
    if (changed) {
      this.user.set(changed);
    }
  }

  protected async unlock(user: User): Promise<void> {
    await this.state.run(async () => this.user.set(await this.api.unlock(user.id)));
  }

  protected async deactivate(user: User): Promise<void> {
    const data: ConfirmDialogData = {
      title: `Deactivate ${user.username}?`,
      message: 'They are logged out at once and cannot log in until you activate them again.',
      action: 'Deactivate',
    };
    const dialog = this.dialog.open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, {
      data,
    });
    if (await firstValueFrom(dialog.afterClosed())) {
      await this.change(user, 'deactivate');
    }
  }

  protected async change(user: User, operation: 'activate' | 'deactivate'): Promise<void> {
    await this.state.run(async () => this.user.set(await this.api.change(user.id, operation)));
  }

  private async load(id: string): Promise<void> {
    this.user.set(undefined);
    const loaded = await this.state.run(async () => this.user.set(await this.api.get(id)));
    const user = this.user();
    if (loaded && user && this.offerRoles && this.mayAssignRoles) {
      this.offerRoles = false;
      await this.assignRoles(user);
    }
  }
}
