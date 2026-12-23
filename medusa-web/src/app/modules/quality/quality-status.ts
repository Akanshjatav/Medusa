import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { FROM_RECEIPT, FROM_RETURN, InspectionStatus, RecallStatus } from './quality-api';

type AnyStatus = InspectionStatus | RecallStatus;

const LABELS: Record<AnyStatus, string> = {
  OPEN: 'Open',
  BLOCKED: 'Blocked',
  DONE: 'Done',
  CLOSED: 'Closed',
};

export function statusLabel(status: AnyStatus): string {
  return LABELS[status];
}

/** What an inspection came from, in words. */
export function sourceLabel(source: string): string {
  if (source === FROM_RETURN) {
    return 'Customer return';
  }
  return source === FROM_RECEIPT ? 'Goods receipt' : source;
}

/** An inspection's or recall's status as a chip: open ones need someone, blocked ones are stuck. */
@Component({
  changeDetection: ChangeDetectionStrategy.OnPush,
  selector: 'app-quality-status',
  template: `<span class="chip" [class.good]="good()" [class.bad]="bad()">{{ label() }}</span>`,
})
export class QualityStatus {
  readonly of = input.required<AnyStatus>();
  protected readonly label = computed(() => statusLabel(this.of()));
  protected readonly good = computed(() => this.of() === 'DONE' || this.of() === 'CLOSED');
  protected readonly bad = computed(() => this.of() === 'BLOCKED');
}
