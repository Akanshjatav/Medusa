import { Component, inject } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { Router, RouterLink } from '@angular/router';
import { ActionState } from '../../core/ui/action-state';
import { PageHeader } from '../../core/ui/page-header';
import { RecordApi } from './record-api';

/** Creates a record and then opens it. The rules match CreateRecordRequest in the backend. */
@Component({
  imports: [
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    PageHeader,
    ReactiveFormsModule,
    RouterLink,
  ],
  selector: 'app-sample-new-record',
  templateUrl: './new-record.html',
})
export class NewRecord {
  private readonly api = inject(RecordApi);
  private readonly router = inject(Router);

  protected readonly state = new ActionState();
  protected readonly form = inject(NonNullableFormBuilder).group({
    name: ['', [Validators.required, Validators.pattern(/\S/), Validators.maxLength(200)]],
    description: ['', [Validators.maxLength(2000)]],
  });

  protected async submit(): Promise<void> {
    if (this.form.invalid || this.state.busy()) {
      this.form.markAllAsTouched();
      return;
    }
    await this.state.run(async () => {
      const record = await this.api.create(this.form.getRawValue());
      await this.router.navigate(['/apps/sample/records', record.id]);
    });
  }
}
