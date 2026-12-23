import { Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { ActionState } from '../../core/ui/action-state';
import { Flow, Subject, WorkflowApi } from './workflow-api';

/** Makes a flow with an empty first draft. Closes with the flow, or undefined. */
@Component({
  imports: [
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    ReactiveFormsModule,
  ],
  selector: 'app-new-flow-dialog',
  styles: `
    form {
      display: flex;
      flex-direction: column;
      min-width: min(28rem, 80vw);
    }
  `,
  template: `
    <h2 mat-dialog-title>New approval flow</h2>
    <mat-dialog-content>
      <form [formGroup]="form" id="new-flow" (ngSubmit)="save()">
        <mat-form-field appearance="outline">
          <mat-label>Approves</mat-label>
          <mat-select formControlName="subjectType">
            @for (subject of subjects(); track subject.key) {
              <mat-option [value]="subject.key">{{ subject.name }}</mat-option>
            }
          </mat-select>
          <mat-error>Choose the records the flow approves.</mat-error>
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>Name</mat-label>
          <input matInput formControlName="name" maxlength="100" />
          <mat-error>Give the flow a name.</mat-error>
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>Key</mat-label>
          <input matInput formControlName="key" maxlength="60" />
          <mat-hint>Never changes. Used to move the flow to another installation.</mat-hint>
          <mat-error>Lowercase letters, digits and dashes.</mat-error>
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>Description (optional)</mat-label>
          <textarea matInput rows="2" formControlName="description" maxlength="500"></textarea>
        </mat-form-field>
      </form>
      <p class="error" role="alert">{{ state.error() }}</p>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button matButton type="button" mat-dialog-close>Cancel</button>
      <button matButton="filled" type="submit" form="new-flow" [disabled]="state.busy()">
        Create
      </button>
    </mat-dialog-actions>
  `,
})
export class NewFlowDialog {
  private readonly api = inject(WorkflowApi);
  private readonly dialog = inject<MatDialogRef<NewFlowDialog, Flow>>(MatDialogRef);

  protected readonly subjects = signal<readonly Subject[]>([]);
  protected readonly state = new ActionState();
  protected readonly form = new FormGroup({
    subjectType: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    name: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.pattern(/\S/)],
    }),
    key: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.pattern(/^[a-z0-9][a-z0-9-]{0,59}$/)],
    }),
    description: new FormControl('', { nonNullable: true }),
  });

  constructor() {
    void this.state.run(async () => this.subjects.set(await this.api.subjects()));
    // Suggest a key from the name until one is typed.
    this.form.controls.name.valueChanges.subscribe((name) => {
      if (!this.form.controls.key.dirty) {
        this.form.controls.key.setValue(
          name
            .toLowerCase()
            .replace(/[^a-z0-9]+/g, '-')
            .replace(/^-+|-+$/g, '')
            .slice(0, 60),
        );
      }
    });
  }

  protected async save(): Promise<void> {
    this.form.markAllAsTouched();
    if (this.form.invalid) {
      return;
    }
    const { subjectType, name, key, description } = this.form.getRawValue();
    let made: Flow | undefined;
    const done = await this.state.run(async () => {
      made = await this.api.createFlow({
        subjectType,
        key,
        name: name.trim(),
        description: description.trim() || null,
      });
    });
    if (done) {
      this.dialog.close(made);
    }
  }
}
