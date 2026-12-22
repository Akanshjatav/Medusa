import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { MatTableModule } from '@angular/material/table';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { Permissions } from '../../core/auth/permissions';
import {
  CustomField,
  CustomFieldApi,
  CustomizableEntity,
  statusText,
  TYPE_LABELS,
} from '../../core/metadata/custom-fields';
import { ActionState } from '../../core/ui/action-state';
import { Icon } from '../../core/ui/icon';
import { listParams, toSort, toText } from '../../core/ui/list-query';
import { PageHeader } from '../../core/ui/page-header';
import { SearchBox } from '../../core/ui/search-box';

export const CUSTOM_FIELDS_URL = '/admin/custom-fields';
const STATUSES = ['published', 'draft', 'retired'] as const;

/** The custom fields of one kind of record. Kind, search and status are in the address. */
@Component({
  imports: [
    Icon,
    MatButtonModule,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatSelectModule,
    MatTableModule,
    PageHeader,
    RouterLink,
    SearchBox,
  ],
  selector: 'app-custom-fields',
  styles: `
    .entity {
      width: 14rem;
    }
    .key {
      color: var(--mds-muted);
      font-family: ui-monospace, monospace;
      font-size: 0.8125rem;
    }
    @media (max-width: 600px) {
      .mat-column-key,
      .mat-column-listColumn {
        display: none;
      }
    }
  `,
  templateUrl: './custom-fields.html',
})
export class CustomFields {
  private readonly api = inject(CustomFieldApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  // From the address.
  readonly entity = input('', { transform: toText });
  readonly search = input('', { transform: toText });
  readonly status = input(undefined, { transform: toSort(STATUSES) });

  protected readonly url = CUSTOM_FIELDS_URL;
  protected readonly typeLabels = TYPE_LABELS;
  protected readonly statusText = statusText;
  protected readonly columns = ['label', 'key', 'type', 'status', 'listColumn'];
  protected readonly entities = signal<readonly CustomizableEntity[]>([]);
  protected readonly fields = signal<readonly CustomField[] | undefined>(undefined);
  protected readonly state = new ActionState();
  protected readonly mayManage = inject(AuthService).hasPermission(Permissions.metadataManage);
  /** The chosen kind, or the first one. */
  protected readonly chosen = computed(() => this.entity() || this.entities()[0]?.key || '');
  protected readonly shown = computed(() => {
    const text = this.search().toLowerCase();
    const status = this.status();
    return (this.fields() ?? []).filter(
      (field) =>
        (!status || field.status.toLowerCase() === status) &&
        (!text || `${label(field)} ${field.key}`.toLowerCase().includes(text)),
    );
  });

  constructor() {
    void this.state.run(async () => this.entities.set(await this.api.entities()));
    effect(() => {
      const entity = this.chosen();
      if (entity) {
        untracked(
          () => void this.state.run(async () => this.fields.set(await this.api.list(entity))),
        );
      }
    });
  }

  protected label = label;

  protected definition(field: CustomField) {
    return (field.published ?? field.draft ?? field.versions[0]).definition;
  }

  protected open(field: CustomField): void {
    void this.router.navigate([CUSTOM_FIELDS_URL, field.id]);
  }

  protected show(change: Record<string, string>): void {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: listParams(change),
      queryParamsHandling: 'merge',
    });
  }
}

function label(field: CustomField): string {
  return (field.published ?? field.draft ?? field.versions[0]).definition.label;
}
