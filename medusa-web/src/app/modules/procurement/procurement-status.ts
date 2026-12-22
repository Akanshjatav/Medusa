import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { OrderStatus, ReceiptStatus, RequisitionStatus } from './procurement-api';

export type AnyStatus = RequisitionStatus | OrderStatus | ReceiptStatus;

const LABELS: Record<AnyStatus, string> = {
  DRAFT: 'Draft',
  SUBMITTED: 'Waiting for approval',
  APPROVED: 'Approved',
  REJECTED: 'Rejected',
  ORDERED: 'Sent to supplier',
  PARTLY_RECEIVED: 'Partly received',
  RECEIVED: 'Received',
  CLOSED: 'Closed',
  CANCELLED: 'Cancelled',
  POSTED: 'Posted',
};

/** States that went well, and states that need someone or ended without result. */
const GOOD = new Set<AnyStatus>(['APPROVED', 'ORDERED', 'PARTLY_RECEIVED', 'RECEIVED', 'POSTED']);
const BAD = new Set<AnyStatus>(['SUBMITTED', 'REJECTED', 'CANCELLED']);

export function statusLabel(status: AnyStatus): string {
  return LABELS[status];
}

/** A requisition's, order's or receipt's status as a chip. */
@Component({
  changeDetection: ChangeDetectionStrategy.OnPush,
  selector: 'app-procurement-status',
  template: `<span class="chip" [class.good]="good()" [class.bad]="bad()">{{ label() }}</span>`,
})
export class ProcurementStatus {
  readonly of = input.required<AnyStatus>();
  protected readonly label = computed(() => statusLabel(this.of()));
  protected readonly good = computed(() => GOOD.has(this.of()));
  protected readonly bad = computed(() => BAD.has(this.of()));
}
