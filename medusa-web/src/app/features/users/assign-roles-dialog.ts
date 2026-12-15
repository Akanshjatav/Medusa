import { Component, inject, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { ActionState } from '../../core/ui/action-state';
import { Role, User, UserApi } from './user-api';

/** Replaces the roles of the given user. Closes with the changed user. */
@Component({
  imports: [MatButtonModule, MatCheckboxModule, MatDialogModule],
  selector: 'app-assign-roles-dialog',
  styleUrl: './user-dialog.scss',
  template: `
    <h2 mat-dialog-title>Roles of {{ user.username }}</h2>
    <mat-dialog-content>
      @for (role of roles(); track role.id) {
        <mat-checkbox [checked]="selected().has(role.id)" (change)="toggle(role, $event.checked)">
          {{ role.name }}
          <div class="description">{{ role.description }}</div>
        </mat-checkbox>
      } @empty {
        <p>{{ state.busy() ? 'Loading…' : 'There are no roles.' }}</p>
      }
      <p class="error" role="alert">{{ state.error() }}</p>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button matButton type="button" mat-dialog-close>Cancel</button>
      <button
        matButton="filled"
        type="button"
        [disabled]="state.busy() || !roles().length"
        (click)="save()"
      >
        Save roles
      </button>
    </mat-dialog-actions>
  `,
})
export class AssignRolesDialog implements OnInit {
  private readonly api = inject(UserApi);
  private readonly dialog = inject<MatDialogRef<AssignRolesDialog, User>>(MatDialogRef);

  protected readonly user = inject<User>(MAT_DIALOG_DATA);
  protected readonly state = new ActionState();
  protected readonly roles = signal<readonly Role[]>([]);
  protected readonly selected = signal<ReadonlySet<string>>(new Set());

  ngOnInit(): void {
    void this.state.run(async () => {
      const roles = await this.api.roles();
      this.selected.set(
        new Set(roles.filter((role) => this.user.roles.includes(role.code)).map((role) => role.id)),
      );
      this.roles.set(roles);
    });
  }

  protected toggle(role: Role, checked: boolean): void {
    const selected = new Set(this.selected());
    if (checked) {
      selected.add(role.id);
    } else {
      selected.delete(role.id);
    }
    this.selected.set(selected);
  }

  protected async save(): Promise<void> {
    await this.state.run(async () => {
      this.dialog.close(await this.api.assignRoles(this.user.id, [...this.selected()]));
    });
  }
}
