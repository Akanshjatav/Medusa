import { ChangeDetectionStrategy, Component, input, OnDestroy, output } from '@angular/core';
import { Icon } from './icon';

/** A search field that reports what was typed after a short pause, or at once on Enter. */
@Component({
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icon],
  selector: 'app-search-box',
  template: `
    <label class="search-box">
      <app-icon name="search" [size]="18" />
      <input
        type="search"
        autocomplete="off"
        [placeholder]="label()"
        [attr.aria-label]="label()"
        [value]="value()"
        (input)="typed($any($event.target).value)"
        (keydown.enter)="flush()"
      />
    </label>
  `,
})
export class SearchBox implements OnDestroy {
  readonly value = input('');
  readonly label = input('Search');
  readonly search = output<string>();

  private timer?: ReturnType<typeof setTimeout>;
  private pending?: string;

  protected typed(value: string): void {
    this.pending = value;
    clearTimeout(this.timer);
    this.timer = setTimeout(() => this.flush(), 300);
  }

  protected flush(): void {
    clearTimeout(this.timer);
    if (this.pending !== undefined) {
      this.search.emit(this.pending.trim());
      this.pending = undefined;
    }
  }

  ngOnDestroy(): void {
    clearTimeout(this.timer);
  }
}
