import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { ApprovalStatus, Assignee, HistoryItem, StepState, TaskStatus } from './workflow-api';

const STATUS: Record<ApprovalStatus | TaskStatus | StepState, string> = {
  RUNNING: 'Waiting',
  APPROVED: 'Approved',
  REJECTED: 'Rejected',
  CANCELLED: 'Withdrawn',
  OPEN: 'Open',
  CLOSED: 'No longer needed',
  ESCALATED: 'Escalated',
  SKIPPED: 'Skipped',
  WAITING: 'Waiting',
  NOT_REACHED: 'Not reached',
};

export function statusLabel(status: ApprovalStatus | TaskStatus | StepState): string {
  return STATUS[status];
}

export function assigneeLabel(assignee: Pick<Assignee, 'type' | 'value'>): string {
  return assignee.type === 'ROLE' ? `anyone with the role ${assignee.value}` : assignee.value;
}

/** One line of an approval's history, in words. */
export function historyLabel(item: HistoryItem, stepName: (key: string | null) => string): string {
  const who = item.actor ?? 'the flow';
  const step = stepName(item.stepKey);
  switch (item.event) {
    case 'STARTED':
      return `Started by ${who}`;
    case 'STEP_SKIPPED':
      return `${step}: skipped, its condition does not hold`;
    case 'STEP_STARTED':
      return `${step}: waiting for a decision`;
    case 'TASK_APPROVED':
      return `${step}: approved by ${who}`;
    case 'TASK_REJECTED':
      return `${step}: rejected by ${who}`;
    case 'STEP_APPROVED':
      return `${step}: approved`;
    case 'STEP_ESCALATED':
      return `${step}: not decided in time, escalated`;
    case 'STEP_TIMED_OUT':
      return `${step}: not decided in time`;
    case 'APPROVED':
      return 'Approved';
    case 'REJECTED':
      return 'Rejected';
    case 'CANCELLED':
      return `Withdrawn by ${who}`;
  }
}

/** A status as a chip: approved is good, rejected is bad, waiting needs someone. */
@Component({
  changeDetection: ChangeDetectionStrategy.OnPush,
  selector: 'app-workflow-status',
  template: `<span class="chip" [class.good]="good()" [class.bad]="bad()">{{ label() }}</span>`,
})
export class WorkflowStatus {
  readonly of = input.required<ApprovalStatus | TaskStatus | StepState>();
  protected readonly label = computed(() => statusLabel(this.of()));
  protected readonly good = computed(() => this.of() === 'APPROVED');
  protected readonly bad = computed(() => this.of() === 'REJECTED');
}
