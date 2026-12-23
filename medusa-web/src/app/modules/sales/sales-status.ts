import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { MovementStatus, OrderStatus } from './order-api';

export type AnyStatus = OrderStatus | MovementStatus;

const LABELS: Record<AnyStatus, string> = {
  DRAFT: 'Draft',
  CONFIRMED: 'Confirmed',
  PARTLY_DISPATCHED: 'Partly dispatched',
  DISPATCHED: 'Dispatched',
  CLOSED: 'Closed',
  CANCELLED: 'Cancelled',
  POSTED: 'Posted',
};

const GOOD = new Set<AnyStatus>(['CONFIRMED', 'PARTLY_DISPATCHED', 'DISPATCHED', 'POSTED']);
const BAD = new Set<AnyStatus>(['CANCELLED']);

export function statusLabel(status: AnyStatus): string {
  return LABELS[status];
}

/** An order's, dispatch's or return's status as a chip. */
@Component({
  changeDetection: ChangeDetectionStrategy.OnPush,
  selector: 'app-sales-status',
  template: `<span class="chip" [class.good]="good()" [class.bad]="bad()">{{ label() }}</span>`,
})
export class SalesStatus {
  readonly of = input.required<AnyStatus>();
  protected readonly label = computed(() => statusLabel(this.of()));
  protected readonly good = computed(() => GOOD.has(this.of()));
  protected readonly bad = computed(() => BAD.has(this.of()));
}
