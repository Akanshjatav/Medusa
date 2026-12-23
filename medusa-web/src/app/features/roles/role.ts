import { DatePipe } from '@angular/common';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { Router, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { Permissions } from '../../core/auth/permissions';
import { ActionState } from '../../core/ui/action-state';
import { ConfirmDialog, ConfirmDialogData } from '../../core/ui/confirm-dialog';
import { Crumb, PageHeader } from '../../core/ui/page-header';
import { PermissionGroup, RoleApi, RoleDetail, ROLES_URL } from './role-api';

/** As RoleRequest in the backend. */
const CODE = /^[a-z0-9][a-z0-9-]{0,49}$/;

/**
 * One role: its name, fixed code and permissions by module, and the people who hold it. Without an
 * ID it creates a role. Only permissions you hold can be ticked or unticked, as the server checks.
 * Built-in roles, and everything for people who may only read, are shown read-only.
 */
@Component({
  imports: [
    DatePipe,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatInputModule,
    PageHeader,
    ReactiveFormsModule,
    RouterLink,
  ],
  selector: 'app-role',
  styles: `
    .groups {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(20rem, 1fr));
      gap: 1rem 1.5rem;
      margin: 0.5rem 0 1rem;
    }
    fieldset {
      display: flex;
      flex-direction: column;
      gap: 0.125rem;
      margin: 0;
      padding: 0;
      border: 0;
    }
    legend {
      display: flex;
      align-items: center;
      gap: 0.5rem;
      padding: 0 0 0.25rem;
      font-weight: 600;
    }
    .key {
      display: block;
      color: var(--mds-muted);
      font-family: ui-monospace, monospace;
      font-size: 0.75rem;
    }
    h2 {
      margin: 0 0 0.25rem;
      font-size: 1rem;
    }
    .note {
      margin: 0 0 1rem;
    }
    .holders {
      margin: 0;
      padding-left: 1.25rem;
    }
  `,
  templateUrl: './role.html',
})
export class RolePage {
  private readonly api = inject(RoleApi);
  private readonly builder = inject(NonNullableFormBuilder);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);

  /** From the address; absent for a new role. */
  readonly id = input<string>();

  protected readonly url = ROLES_URL;
  protected readonly mayManage = inject(AuthService).hasPermission(Permissions.roleManage);
  protected readonly role = signal<RoleDetail | undefined>(undefined);
  protected readonly groups = signal<readonly PermissionGroup[]>([]);
  protected readonly chosen = signal<ReadonlySet<string>>(new Set());
  protected readonly state = new ActionState();
  protected readonly form = this.builder.group({
    name: ['', [Validators.required, Validators.pattern(/\S/), Validators.maxLength(100)]],
    code: ['', [Validators.required, Validators.pattern(CODE)]],
    description: ['', [Validators.maxLength(500)]],
  });
  protected readonly editable = computed(() => this.mayManage && !this.role()?.builtIn);
  protected readonly title = computed(() => this.role()?.name ?? (this.id() ? 'Role' : 'New role'));
  protected readonly crumbs = computed<Crumb[]>(() => [{ label: 'Roles', url: ROLES_URL }]);
  /** Permissions the role has that no installed module offers any more. */
  protected readonly unlisted = computed(() => {
    const listed = new Set(this.groups().flatMap((group) => group.permissions.map((p) => p.key)));
    return [...this.chosen()].filter((key) => !listed.has(key)).sort();
  });

  constructor() {
    void this.state.run(async () => this.groups.set(await this.api.permissions()));
    effect(() => {
      const id = this.id();
      untracked(() => {
        if (id) {
          void this.state.run(async () => this.show(await this.api.get(id)));
        } else {
          this.form.controls.code.enable();
        }
      });
    });
  }

  protected toggle(key: string, on: boolean): void {
    const next = new Set(this.chosen());
    if (on) {
      next.add(key);
    } else {
      next.delete(key);
    }
    this.chosen.set(next);
    this.form.markAsDirty();
  }

  protected count(group: PermissionGroup): number {
    return group.permissions.filter((permission) => this.chosen().has(permission.key)).length;
  }

  protected async save(): Promise<void> {
    if (this.form.invalid || this.state.busy()) {
      this.form.markAllAsTouched();
      return;
    }
    const { name, code, description } = this.form.getRawValue();
    const change = {
      name: name.trim(),
      description: description.trim(),
      permissions: [...this.chosen()].sort(),
    };
    const role = this.role();
    await this.state.run(async () => {
      if (role) {
        this.show(await this.api.update(role.id, change));
      } else {
        const created = await this.api.create({ ...change, code });
        await this.router.navigate([ROLES_URL, created.id], { replaceUrl: true });
      }
    });
  }

  protected async delete(role: RoleDetail): Promise<void> {
    const data: ConfirmDialogData = {
      title: `Delete ${role.name}?`,
      message: 'The role is gone for good. Approval flows and rules can no longer name it.',
      action: 'Delete',
    };
    const dialog = this.dialog.open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, {
      data,
    });
    if (!(await firstValueFrom(dialog.afterClosed()))) {
      return;
    }
    await this.state.run(async () => {
      await this.api.delete(role.id);
      await this.router.navigate([ROLES_URL]);
    });
  }

  private show(role: RoleDetail): void {
    this.role.set(role);
    this.chosen.set(new Set(role.permissions));
    this.form.reset({ name: role.name, code: role.code, description: role.description });
    this.form.controls.code.disable();
    if (this.editable()) {
      this.form.controls.name.enable();
      this.form.controls.description.enable();
    } else {
      this.form.controls.name.disable();
      this.form.controls.description.disable();
    }
  }
}
