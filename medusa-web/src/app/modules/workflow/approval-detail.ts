import { DatePipe } from '@angular/common';
import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { MatDialog } from '@angular/material/dialog';
import { RouterLink } from '@angular/router';
import { ActionState } from '../../core/ui/action-state';
import { PageHeader } from '../../core/ui/page-header';
import { ApprovalView } from './approval-view';
import { decideTask } from './decide';
import { Approval, RECORD_URLS, StepItem, TaskItem, TASKS_URL, WorkflowApi } from './workflow-api';
import { WorkflowStatus } from './workflow-labels';

/** One approval of a record: its steps, who decided what, and its history. */
@Component({
  imports: [ApprovalView, DatePipe, PageHeader, RouterLink, WorkflowStatus],
  selector: 'app-approval-detail',
  template: `
    @if (approval(); as approval) {
      <app-page-header [title]="'Approval of ' + approval.reference" [crumbs]="crumbs">
        <app-workflow-status status [of]="approval.status" />
      </app-page-header>
      <p class="error" role="alert">{{ state.error() }}</p>
      <section class="panel">
        <dl class="fields">
          <div>
            <dt>Record</dt>
            <dd>
              @if (recordUrl(approval); as url) {
                <a [routerLink]="[url, approval.subjectId]">{{ approval.reference }}</a>
              } @else {
                {{ approval.reference }}
              }
              <span class="muted">· {{ approval.subjectName }}</span>
            </dd>
          </div>
          <div>
            <dt>Flow</dt>
            <dd>
              {{ approval.definitionName }}, version {{ approval.version }}, round
              {{ approval.round }}
            </dd>
          </div>
          <div>
            <dt>Asked</dt>
            <dd>{{ approval.startedAt | date: 'medium' }} by {{ approval.startedBy }}</dd>
          </div>
          @if (approval.finishedAt) {
            <div>
              <dt>Finished</dt>
              <dd>{{ approval.finishedAt | date: 'medium' }}</dd>
            </div>
          }
        </dl>
      </section>
      <section class="panel">
        <app-approval-view
          [approval]="approval"
          [busy]="state.busy()"
          (decide)="decide(approval, $event)"
        />
      </section>
    } @else {
      <app-page-header title="Approval" [crumbs]="crumbs" />
      <p class="error" role="alert">{{ state.error() }}</p>
      @if (state.busy()) {
        <p class="muted">Loading…</p>
      }
    }
  `,
})
export class ApprovalDetail {
  private readonly api = inject(WorkflowApi);
  private readonly dialog = inject(MatDialog);

  /** From the address. */
  readonly id = input.required<string>();

  protected readonly crumbs = [{ label: 'My tasks', url: TASKS_URL }];
  protected readonly approval = signal<Approval | undefined>(undefined);
  protected readonly state = new ActionState();

  constructor() {
    effect(() => {
      const id = this.id();
      untracked(() => void this.load(id));
    });
  }

  protected recordUrl(approval: Approval): string | undefined {
    return RECORD_URLS[approval.subjectType];
  }

  protected async decide(
    approval: Approval,
    { task, step, decision }: { task: TaskItem; step: StepItem; decision: 'APPROVE' | 'REJECT' },
  ): Promise<void> {
    const done = await decideTask(this.dialog, this.api, this.state, task.id, {
      reference: approval.reference,
      step: step.name,
      decision,
    });
    if (done) {
      await this.load(approval.id);
    }
  }

  private async load(id: string): Promise<void> {
    await this.state.run(async () => this.approval.set(await this.api.approval(id)));
  }
}
