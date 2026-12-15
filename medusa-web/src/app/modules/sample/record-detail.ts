import { DatePipe } from '@angular/common';
import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { AuthService } from '../../core/auth/auth.service';
import { ActionState } from '../../core/ui/action-state';
import { PageHeader } from '../../core/ui/page-header';
import { RecordApi, SampleRecord } from './record-api';

@Component({
  imports: [DatePipe, PageHeader],
  selector: 'app-sample-record-detail',
  templateUrl: './record-detail.html',
})
export class RecordDetail {
  private readonly api = inject(RecordApi);

  /** From the address. */
  readonly id = input.required<string>();

  protected readonly crumbs = [{ label: 'Sample records', url: '/apps/sample/records' }];
  protected readonly userId = inject(AuthService).user()?.id;
  protected readonly record = signal<SampleRecord | undefined>(undefined);
  protected readonly state = new ActionState();

  constructor() {
    effect(() => {
      const id = this.id();
      untracked(() => void this.load(id));
    });
  }

  private async load(id: string): Promise<void> {
    this.record.set(undefined);
    await this.state.run(async () => this.record.set(await this.api.get(id)));
  }
}
