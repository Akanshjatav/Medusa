import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { DocumentStatus } from './stock-api';

/** The state of a stock document as a chip. A posted document that was undone shows as Reversed or Partly reversed. */
@Component({
  changeDetection: ChangeDetectionStrategy.OnPush,
  selector: 'app-stock-status',
  template: `<span
    class="chip"
    [class.good]="label() === 'Posted'"
    [class.bad]="label() !== 'Posted' && label() !== 'Draft'"
    >{{ label() }}</span
  >`,
})
export class StockStatus {
  readonly of = input.required<DocumentStatus>();
  readonly reversed = input(false);
  /** Ignored when `reversed` is set. */
  readonly partlyReversed = input(false);
  protected readonly label = computed(() => {
    switch (this.of()) {
      case 'DRAFT':
        return 'Draft';
      case 'CANCELLED':
        return 'Cancelled';
      case 'POSTED':
        return this.reversed() ? 'Reversed' : this.partlyReversed() ? 'Partly reversed' : 'Posted';
    }
  });
}
