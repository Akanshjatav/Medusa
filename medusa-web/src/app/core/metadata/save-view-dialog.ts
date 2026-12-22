import { Component, inject } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { ActionState } from '../ui/action-state';
import { SavedView, SavedViewApi, ViewSettings } from './saved-views';

export interface SaveViewData {
  readonly list: string;
  /** What the view keeps: the list as it is now, or the view's own settings when renaming. */
  readonly settings: ViewSettings;
  /** The view to rename or share; absent for a new one. */
  readonly view?: SavedView;
  /** Whether the user may share views. */
  readonly mayShare: boolean;
}

/** Saves a new view, or renames or shares one. Closes with the saved view. */
@Component({
  imports: [
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    ReactiveFormsModule,
  ],
  selector: 'app-save-view-dialog',
  styles: `
    .fields {
      display: flex;
      flex-direction: column;
      gap: 0.5rem;
      min-width: min(22rem, 80vw);
    }
  `,
  template: `
    <h2 mat-dialog-title>{{ data.view ? 'Rename or share view' : 'Save as new view' }}</h2>
    <mat-dialog-content>
      <div class="fields">
        <mat-form-field appearance="outline">
          <mat-label>Name</mat-label>
          <input
            matInput
            autocomplete="off"
            cdkFocusInitial
            [formControl]="form.controls.name"
            (keydown.enter)="save()"
          />
          <mat-error>Enter a name of at most 100 characters.</mat-error>
        </mat-form-field>
        @if (data.mayShare) {
          <mat-checkbox [formControl]="form.controls.shared"
            >Share with everyone in the organization</mat-checkbox
          >
        }
        <p class="error" role="alert">{{ state.error() }}</p>
      </div>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button matButton type="button" mat-dialog-close>Cancel</button>
      <button matButton="filled" type="button" [disabled]="state.busy()" (click)="save()">
        Save
      </button>
    </mat-dialog-actions>
  `,
})
export class SaveViewDialog {
  protected readonly data = inject<SaveViewData>(MAT_DIALOG_DATA);
  private readonly api = inject(SavedViewApi);
  private readonly dialog = inject<MatDialogRef<SaveViewDialog, SavedView>>(MatDialogRef);

  protected readonly state = new ActionState();
  protected readonly form = inject(NonNullableFormBuilder).group({
    name: [
      this.data.view?.name ?? '',
      [Validators.required, Validators.pattern(/\S/), Validators.maxLength(100)],
    ],
    shared: [this.data.view?.shared ?? false],
  });

  protected async save(): Promise<void> {
    if (this.form.invalid || this.state.busy()) {
      this.form.markAllAsTouched();
      return;
    }
    const changes = { ...this.form.getRawValue(), settings: this.data.settings };
    await this.state.run(async () => {
      const view = this.data.view
        ? await this.api.update(this.data.view.id, changes)
        : await this.api.create(this.data.list, changes);
      this.dialog.close(view);
    });
  }
}
