import { DatePipe } from '@angular/common';
import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { MatDialog } from '@angular/material/dialog';
import { RouterLink } from '@angular/router';
import { ActionState } from '../../core/ui/action-state';
import { ApprovalView } from './approval-view';
import { decideTask } from './decide';
import { Approval, APPROVALS_URL, StepItem, TaskItem, WorkflowApi } from './workflow-api';
import { WorkflowStatus } from './workflow-labels';

/**
 * The latest approval of a purchase order, on the order's page. Shown only when there is one the
 * user may read: they asked for it, have a task in it, or may view flows.
 */
@Component({
  imports: [ApprovalView, DatePipe, RouterLink, WorkflowStatus],
  selector: 'app-order-approval-panel',
  template: `
    @if (approval(); as approval) {
      <section class="panel">
        <div class="toolbar">
          <h2 class="section-title">Approval</h2>
          <app-workflow-status [of]="approval.status" />
          <span class="muted">
            {{ approval.definitionName }} version {{ approval.version }}, round
            {{ approval.round }} · asked {{ approval.startedAt | date: 'medium' }} by
            {{ approval.startedBy }}
          </span>
          <a [routerLink]="[approvalsUrl, approval.id]">Open</a>
        </div>
        <p class="error" role="alert">{{ state.error() }}</p>
        <app-approval-view
          [approval]="approval"
          [busy]="state.busy()"
          (decide)="decide(approval, $event)"
        />
      </section>
    }
  `,
})
export class OrderApprovalPanel {
  private readonly api = inject(WorkflowApi);
  private readonly dialog = inject(MatDialog);

  readonly recordId = input.required<string>();

  protected readonly approvalsUrl = APPROVALS_URL;
  protected readonly approval = signal<Approval | null>(null);
  protected readonly state = new ActionState();

  constructor() {
    effect(() => {
      const id = this.recordId();
      untracked(() => void this.load(id));
    });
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
      // The order's status changed with it.
      location.reload();
    }
  }

  private async load(id: string): Promise<void> {
    await this.state.run(async () =>
      this.approval.set(await this.api.latest('procurement.purchase-order', id)),
    );
  }
}
