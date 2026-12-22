import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { APP_CONFIG } from '../config/app-config';

/** As CustomFieldType in medusa-contracts. */
export const CUSTOM_FIELD_TYPES = [
  'TEXT',
  'LONG_TEXT',
  'INTEGER',
  'DECIMAL',
  'BOOLEAN',
  'DATE',
  'CHOICE',
] as const;
export type CustomFieldType = (typeof CUSTOM_FIELD_TYPES)[number];

export const TYPE_LABELS: Record<CustomFieldType, string> = {
  TEXT: 'Text',
  LONG_TEXT: 'Long text',
  INTEGER: 'Whole number',
  DECIMAL: 'Decimal number',
  BOOLEAN: 'Yes/no',
  DATE: 'Date',
  CHOICE: 'Drop-down',
};

export interface CustomFieldOption {
  /** Stored on records; never shown. */
  readonly value: string;
  readonly label: string;
}

/** What a field looks like in one version. */
export interface CustomFieldDefinition {
  readonly key: string;
  readonly label: string;
  readonly description: string | null;
  readonly type: CustomFieldType;
  readonly required: boolean;
  readonly position: number;
  readonly listColumn: boolean;
  readonly maxLength: number | null;
  readonly minimum: number | null;
  readonly maximum: number | null;
  readonly decimalPlaces: number | null;
  readonly options: readonly CustomFieldOption[];
}

/** A definition without its key, as it is sent. */
export type CustomFieldChanges = Omit<CustomFieldDefinition, 'key'>;

export type VersionStatus = 'DRAFT' | 'PUBLISHED' | 'SUPERSEDED';

export interface CustomFieldVersion {
  readonly version: number;
  readonly status: VersionStatus;
  readonly definition: CustomFieldDefinition;
  readonly createdAt: string;
  readonly createdBy: string;
  readonly publishedAt: string | null;
  readonly publishedBy: string | null;
}

/** DRAFT: never published. RETIRED: published once, not now. */
export type CustomFieldStatus = 'DRAFT' | 'PUBLISHED' | 'RETIRED';

export interface CustomField {
  readonly id: string;
  readonly entity: string;
  readonly moduleId: string;
  readonly key: string;
  readonly status: CustomFieldStatus;
  readonly published: CustomFieldVersion | null;
  readonly draft: CustomFieldVersion | null;
  /** The newest first. */
  readonly versions: readonly CustomFieldVersion[];
  readonly createdAt: string;
}

export interface CustomizableEntity {
  /** Such as inventory.product. */
  readonly key: string;
  readonly label: string;
  readonly moduleId: string;
  /** Names no custom field may use. */
  readonly systemFields: readonly string[];
}

/** Values of custom fields by key: text, numbers and yes/no. */
export type CustomValues = Readonly<Record<string, string | number | boolean>>;

/** Custom fields of the whole instance (decision 32). */
@Injectable({ providedIn: 'root' })
export class CustomFieldApi {
  private readonly http = inject(HttpClient);
  private readonly url = `${inject(APP_CONFIG).apiBaseUrl}/api/v1/platform/custom-fields`;

  entities(): Promise<readonly CustomizableEntity[]> {
    return firstValueFrom(this.http.get<CustomizableEntity[]>(`${this.url}/entities`));
  }

  /** What forms and lists show, in order. Every logged-in user may read it. */
  published(entity: string): Promise<readonly CustomFieldDefinition[]> {
    return firstValueFrom(
      this.http.get<CustomFieldDefinition[]>(`${this.url}/published`, { params: { entity } }),
    );
  }

  list(entity: string): Promise<readonly CustomField[]> {
    return firstValueFrom(this.http.get<CustomField[]>(this.url, { params: { entity } }));
  }

  get(id: string): Promise<CustomField> {
    return firstValueFrom(this.http.get<CustomField>(`${this.url}/${id}`));
  }

  create(entity: string, key: string, definition: CustomFieldChanges): Promise<CustomField> {
    return firstValueFrom(this.http.post<CustomField>(this.url, { entity, key, definition }));
  }

  saveDraft(id: string, definition: CustomFieldChanges): Promise<CustomField> {
    return firstValueFrom(this.http.put<CustomField>(`${this.url}/${id}/draft`, definition));
  }

  /** Null when the field was only ever a draft and is gone now. */
  async discardDraft(id: string): Promise<CustomField | null> {
    return firstValueFrom(this.http.delete<CustomField | null>(`${this.url}/${id}/draft`));
  }

  publish(id: string): Promise<CustomField> {
    return firstValueFrom(this.http.post<CustomField>(`${this.url}/${id}/publish`, null));
  }

  restore(id: string, version: number): Promise<CustomField> {
    return firstValueFrom(
      this.http.post<CustomField>(`${this.url}/${id}/versions/${version}/restore`, null),
    );
  }

  retire(id: string): Promise<CustomField> {
    return firstValueFrom(this.http.post<CustomField>(`${this.url}/${id}/retire`, null));
  }
}

/** A stored value as people read it: option labels, Yes or No, dates in the local format. */
export function displayValue(
  field: CustomFieldDefinition,
  value: string | number | boolean | undefined,
): string {
  if (value === undefined || value === null || value === '') {
    return '—';
  }
  switch (field.type) {
    case 'BOOLEAN':
      return value ? 'Yes' : 'No';
    case 'CHOICE':
      return field.options.find((option) => option.value === value)?.label ?? String(value);
    case 'DATE': {
      const [year, month, day] = String(value).split('-').map(Number);
      return new Date(year, month - 1, day).toLocaleDateString(undefined, {
        dateStyle: 'medium',
      });
    }
    default:
      return String(value);
  }
}

/** The label of a field's status, for lists. */
export function statusText(field: CustomField): string {
  if (field.published && field.draft) {
    return `Published v${field.published.version} · draft v${field.draft.version}`;
  }
  if (field.published) {
    return `Published v${field.published.version}`;
  }
  return field.status === 'RETIRED' ? 'Retired' : 'Draft';
}
