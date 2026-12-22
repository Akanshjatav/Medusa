import { NgComponentOutlet } from '@angular/common';
import { Component, computed, effect, inject, input, signal, Type, untracked } from '@angular/core';
import { FRONTEND_MODULES } from './frontend-module';
import { NavigationService } from './navigation.service';

/**
 * Shows the sections that other modules add to a page through a named slot, for the record on
 * the page. A section appears only while its module is active and the user may open it.
 */
@Component({
  imports: [NgComponentOutlet],
  selector: 'app-record-panels',
  styles: `
    :host {
      display: flex;
      flex-direction: column;
      gap: 1.25rem;
      margin-top: 1.25rem;
    }
    :host:empty {
      display: none;
    }
  `,
  template: `
    @for (panel of shown(); track panel) {
      <ng-container *ngComponentOutlet="panel; inputs: { recordId: recordId() }" />
    }
  `,
})
export class RecordPanels {
  private readonly navigation = inject(NavigationService);
  private readonly panels = inject(FRONTEND_MODULES).flatMap(({ panels }) => panels ?? []);

  readonly slot = input.required<string>();
  readonly recordId = input.required<string>();

  private readonly loaded = signal<ReadonlyMap<string, Type<unknown>>>(new Map());
  protected readonly shown = computed(() => {
    const keys = new Set(this.navigation.entries().map((entry) => entry.routeKey));
    const loaded = this.loaded();
    return this.panels
      .filter((panel) => panel.slot === this.slot() && keys.has(panel.routeKey))
      .flatMap((panel) => {
        const component = loaded.get(panel.routeKey);
        return component ? [component] : [];
      });
  });

  constructor() {
    effect(() => {
      const keys = new Set(this.navigation.entries().map((entry) => entry.routeKey));
      const wanted = this.panels.filter(
        (panel) => panel.slot === this.slot() && keys.has(panel.routeKey),
      );
      untracked(() => {
        for (const panel of wanted) {
          if (!this.loaded().has(panel.routeKey)) {
            void panel
              .load()
              .then((component) =>
                this.loaded.update((current) => new Map(current).set(panel.routeKey, component)),
              );
          }
        }
      });
    });
  }
}
