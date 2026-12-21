import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { DocumentStatus } from './stock-api';

/** The state of a stock document as a chip. A posted document that was undone shows as Reversed. */
@Component({
  changeDetection: ChangeDetectionStrategy.OnPush,
  selector: 'app-stock-status',
  template: `<span
    class="chip"
    [class.good]="label() === 'Posted'"
    [class.bad]="label() === 'Reversed' || label() === 'Cancelled'"
    >{{ label() }}</span
  >`,
})
export class StockStatus {
  readonly of = input.required<DocumentStatus>();
  readonly reversed = input(false);
  protected readonly label = computed(() => {
    switch (this.of()) {
      case 'DRAFT':
        return 'Draft';
      case 'CANCELLED':
        return 'Cancelled';
      case 'POSTED':
        return this.reversed() ? 'Reversed' : 'Posted';
    }
  });
}
