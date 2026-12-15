import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';

export interface Crumb {
  readonly label: string;
  readonly url: string;
}

/**
 * The top of a page: the way back as breadcrumbs, the title, and the page's actions. Put a status
 * chip in it with the attribute `status`; everything else lands on the right as an action.
 */
@Component({
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink],
  selector: 'app-page-header',
  template: `
    @if (crumbs().length) {
      <nav class="crumbs" aria-label="Breadcrumbs">
        @for (crumb of crumbs(); track crumb.url) {
          <a [routerLink]="crumb.url">{{ crumb.label }}</a>
          <span aria-hidden="true">/</span>
        }
        <span aria-current="page">{{ title() }}</span>
      </nav>
    }
    <div class="title">
      <h1>{{ title() }}</h1>
      <ng-content select="[status]" />
      <div class="actions"><ng-content /></div>
    </div>
  `,
})
export class PageHeader {
  readonly title = input.required<string>();
  readonly crumbs = input<readonly Crumb[]>([]);
}
