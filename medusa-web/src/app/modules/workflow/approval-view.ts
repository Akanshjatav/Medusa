import { DatePipe } from '@angular/common';
import { Component, computed, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { describeCondition, Fact } from '../../core/ui/condition-editor';
import { Approval, StepItem, TaskItem } from './workflow-api';
import { assigneeLabel, historyLabel, WorkflowStatus } from './workflow-labels';

/** An approval's steps, with who is asked and what they decided, and its history. */
@Component({
  imports: [DatePipe, MatButtonModule, WorkflowStatus],
  selector: 'app-approval-view',
  styles: `
    ol {
      list-style: none;
      margin: 0;
      padding: 0;
      display: flex;
      flex-direction: column;
      gap: 0.75rem;
    }
    .step {
      border: 1px solid var(--mds-line);
      border-radius: var(--mds-radius-small);
      padding: 0.75rem 1rem;
    }
    .step.waiting {
      border-color: var(--mds-accent);
    }
    .head {
      display: flex;
      gap: 0.75rem;
      align-items: center;
      flex-wrap: wrap;
    }
    .head strong {
      font-weight: 600;
    }
    .task {
      display: flex;
      gap: 0.75rem;
      align-items: center;
      flex-wrap: wrap;
      margin-top: 0.5rem;
      font-size: 0.875rem;
    }
    .history {
      margin: 1rem 0 0;
      padding-left: 1.25rem;
      font-size: 0.875rem;
    }
    .history li {
      margin: 0.25rem 0;
    }
    h3 {
      font-size: 1rem;
      margin: 1.25rem 0 0.5rem;
    }
  `,
  template: `
    <ol>
      @for (step of approval().steps; track step.key) {
        <li class="step" [class.waiting]="step.state === 'WAITING'">
          <div class="head">
            <strong>{{ step.index + 1 }}. {{ step.name }}</strong>
            <app-workflow-status [of]="step.state" />
            <span class="muted">
              {{ step.approval === 'ALL' ? 'Everyone asked' : 'Any one asked' }} decides
              @if (step.condition) {
                · when {{ describe(step) }}
              }
            </span>
          </div>
          @for (task of step.tasks; track task.id) {
            <div class="task">
              <span>{{ assignee(task) }}{{ task.escalation ? ' (escalated)' : '' }}</span>
              <app-workflow-status [of]="task.status" />
              @if (task.decidedBy) {
                <span class="muted"
                  >by {{ task.decidedBy }} {{ task.finishedAt | date: 'medium' }}</span
                >
              }
              @if (task.comment) {
                <span>“{{ task.comment }}”</span>
              }
              @if (task.status === 'OPEN' && task.dueAt) {
                <span class="muted">due {{ task.dueAt | date: 'medium' }}</span>
              }
              @if (task.canDecide) {
                <button
                  matButton="filled"
                  type="button"
                  [disabled]="busy()"
                  (click)="decide.emit({ task, step, decision: 'APPROVE' })"
                >
                  Approve
                </button>
                <button
                  matButton="outlined"
                  type="button"
                  [disabled]="busy()"
                  (click)="decide.emit({ task, step, decision: 'REJECT' })"
                >
                  Reject
                </button>
              }
            </div>
          }
        </li>
      }
    </ol>
    <h3>History</h3>
    <ul class="history">
      @for (item of approval().history; track item.sequence) {
        <li>
          {{ line(item) }}{{ item.comment ? ': “' + item.comment + '”' : '' }}
          <span class="muted">· {{ item.at | date: 'medium' }}</span>
        </li>
      }
    </ul>
  `,
})
export class ApprovalView {
  readonly approval = input.required<Approval>();
  readonly busy = input(false);
  readonly decide = output<{ task: TaskItem; step: StepItem; decision: 'APPROVE' | 'REJECT' }>();

  /** The facts named in conditions, as plain keys: the record's own labels are not sent. */
  private readonly facts = computed<readonly Fact[]>(() =>
    Object.keys(this.approval().facts).map((key) => ({ key, label: key, type: 'TEXT' })),
  );

  protected describe(step: StepItem): string {
    return describeCondition(step.condition, this.facts());
  }

  protected assignee(task: TaskItem): string {
    return assigneeLabel({ type: task.assigneeType, value: task.assigneeValue });
  }

  protected line(item: Approval['history'][number]): string {
    return historyLabel(
      item,
      (key) => this.approval().steps.find((step) => step.key === key)?.name ?? key ?? '',
    );
  }
}
