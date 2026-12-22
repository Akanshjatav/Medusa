import { DatePipe } from '@angular/common';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import {
  AbstractControl,
  FormArray,
  NonNullableFormBuilder,
  ReactiveFormsModule,
  Validators,
} from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTableModule } from '@angular/material/table';
import { Router, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { Permissions } from '../../core/auth/permissions';
import {
  CUSTOM_FIELD_TYPES,
  CustomField,
  CustomFieldApi,
  CustomFieldChanges,
  CustomFieldDefinition,
  CustomFieldType,
  CustomFieldVersion,
  CustomizableEntity,
  statusText,
  TYPE_LABELS,
} from '../../core/metadata/custom-fields';
import { ActionState } from '../../core/ui/action-state';
import { ConfirmDialog, ConfirmDialogData } from '../../core/ui/confirm-dialog';
import { Icon } from '../../core/ui/icon';
import { Crumb, PageHeader } from '../../core/ui/page-header';
import { CUSTOM_FIELDS_URL } from './custom-fields';

const KEY = /^[a-z][A-Za-z0-9]{0,49}$/;
const OPTION_VALUE = /^[A-Za-z0-9_.-]{1,50}$/;
const NUMBER = /^\s*-?\d{1,15}(\.\d{1,4})?\s*$/;
const TEXT_LIMIT: Partial<Record<CustomFieldType, number>> = { TEXT: 500, LONG_TEXT: 4000 };

/**
 * One custom field: its draft as a form, its versions, and publishing, restoring and retiring.
 * Without an ID it creates a field for the kind of record in the address. People who may only
 * read see the newest version read-only. The rules match CustomFieldDefinition in the backend.
 */
@Component({
  imports: [
    DatePipe,
    Icon,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatTableModule,
    PageHeader,
    ReactiveFormsModule,
    RouterLink,
  ],
  selector: 'app-custom-field',
  styles: `
    .rows {
      display: flex;
      flex-direction: column;
      align-items: flex-start;
      gap: 0.5rem;
      margin: 0;
      padding: 0;
      border: 0;
    }
    legend {
      padding: 0;
      font-weight: 600;
    }
    .pair {
      display: flex;
      align-items: flex-start;
      gap: 0.5rem;
      width: 100%;
    }
    .pair mat-form-field {
      flex: 1;
    }
    .pair button {
      margin-top: 0.5rem;
    }
    h2 {
      margin: 0 0 0.75rem;
      font-size: 1rem;
    }
    .note {
      margin: 0 0 1rem;
    }
    .restore-note {
      padding: 0 1rem 1rem;
    }
  `,
  templateUrl: './custom-field.html',
})
export class CustomFieldPage {
  private readonly api = inject(CustomFieldApi);
  private readonly builder = inject(NonNullableFormBuilder);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);

  /** From the address; absent for a new field. */
  readonly id = input<string>();
  /** From the address, for a new field. */
  readonly entity = input<string>();

  protected readonly types = CUSTOM_FIELD_TYPES;
  protected readonly typeLabels = TYPE_LABELS;
  protected readonly statusText = statusText;
  protected readonly versionColumns = ['version', 'status', 'label', 'published', 'actions'];
  protected readonly mayManage = inject(AuthService).hasPermission(Permissions.metadataManage);
  protected readonly field = signal<CustomField | undefined>(undefined);
  protected readonly entities = signal<readonly CustomizableEntity[]>([]);
  protected readonly state = new ActionState();
  protected readonly form = this.builder.group({
    key: ['', [Validators.required, Validators.pattern(KEY)]],
    label: ['', [Validators.required, Validators.pattern(/\S/), Validators.maxLength(100)]],
    description: ['', [Validators.maxLength(500)]],
    type: this.builder.control<CustomFieldType>('TEXT'),
    required: [false],
    listColumn: [false],
    position: [0, [Validators.required, Validators.min(0), Validators.max(9999)]],
    maxLength: [100, [Validators.required, Validators.min(1)]],
    minimum: ['', [Validators.pattern(NUMBER)]],
    maximum: ['', [Validators.pattern(NUMBER)]],
    decimalPlaces: [2, [Validators.required, Validators.min(0), Validators.max(4)]],
    options: this.builder.array<ReturnType<CustomFieldPage['optionRow']>>([]),
  });
  /** The form's type, as a signal for the template. */
  protected readonly type = signal<CustomFieldType>('TEXT');
  protected readonly entityLabel = computed(() => {
    const key = this.field()?.entity ?? this.entity() ?? '';
    return this.entities().find((entity) => entity.key === key)?.label ?? key;
  });
  protected readonly title = computed(() => {
    const field = this.field();
    return field ? this.newest(field).label : `New ${this.entityLabel().toLowerCase()} field`;
  });
  protected readonly crumbs = computed<Crumb[]>(() => [
    { label: 'Custom fields', url: CUSTOM_FIELDS_URL },
  ]);
  /** Whether the form is shown: to managers, for a new field or one that is not retired without a draft. */
  protected readonly editable = computed(() => this.mayManage && (!this.id() || !!this.field()));

  constructor() {
    this.form.controls.type.valueChanges.subscribe((type) => this.typeChanged(type));
    effect(() => {
      const id = this.id();
      untracked(() => void this.load(id));
    });
  }

  protected get optionRows(): FormArray {
    return this.form.controls.options;
  }

  protected newest(field: CustomField): CustomFieldDefinition {
    return (field.draft ?? field.published ?? field.versions[0]).definition;
  }

  protected typeLabel(version: CustomFieldVersion): string {
    return TYPE_LABELS[version.definition.type];
  }

  protected textLimit(): number {
    return TEXT_LIMIT[this.type()] ?? 0;
  }

  protected addOption(): void {
    this.optionRows.push(this.optionRow());
  }

  protected removeOption(index: number): void {
    this.optionRows.removeAt(index);
  }

  /** Saves the form as the draft; a new field is created as a draft. */
  protected async save(): Promise<void> {
    if (this.form.invalid || this.state.busy()) {
      this.form.markAllAsTouched();
      return;
    }
    const changes = this.changes();
    const field = this.field();
    await this.state.run(async () => {
      if (field) {
        this.show(await this.api.saveDraft(field.id, changes));
      } else {
        const created = await this.api.create(
          this.entity() ?? '',
          this.form.controls.key.value,
          changes,
        );
        await this.router.navigate([CUSTOM_FIELDS_URL, created.id], { replaceUrl: true });
      }
    });
  }

  protected async publish(field: CustomField): Promise<void> {
    if (this.form.dirty) {
      this.form.markAllAsTouched();
      if (this.form.invalid) {
        return;
      }
      // Unsaved changes are saved first, so what is published is what the form shows.
      if (
        !(await this.state.run(async () =>
          this.show(await this.api.saveDraft(field.id, this.changes())),
        ))
      ) {
        return;
      }
    }
    const confirmed = await this.confirm({
      title: `Publish ${this.newest(field).label}?`,
      message: field.published
        ? 'Product forms and lists use the new version at once. The current version stays in the history and can be restored.'
        : 'It appears on product forms at once.',
      action: 'Publish',
    });
    if (confirmed) {
      await this.state.run(async () => this.show(await this.api.publish(field.id)));
    }
  }

  protected async discard(field: CustomField): Promise<void> {
    const onlyDraft = !field.published && field.versions.length === 1;
    const confirmed = await this.confirm({
      title: 'Discard the draft?',
      message: onlyDraft
        ? 'The field was never published, so it is removed completely.'
        : 'The published version stays as it is.',
      action: 'Discard',
    });
    if (!confirmed) {
      return;
    }
    await this.state.run(async () => {
      const left = await this.api.discardDraft(field.id);
      if (left) {
        this.show(left);
      } else {
        await this.router.navigate([CUSTOM_FIELDS_URL], { queryParams: { entity: field.entity } });
      }
    });
  }

  protected async restore(field: CustomField, version: CustomFieldVersion): Promise<void> {
    const confirmed = await this.confirm({
      title: `Restore version ${version.version}?`,
      message: `It is published again as a new version, labelled “${version.definition.label}”.${
        field.published ? '' : ' Values products had for this field show again.'
      }`,
      action: 'Restore',
    });
    if (confirmed) {
      await this.state.run(async () =>
        this.show(await this.api.restore(field.id, version.version)),
      );
    }
  }

  protected async retire(field: CustomField): Promise<void> {
    const confirmed = await this.confirm({
      title: `Retire ${this.newest(field).label}?`,
      message:
        'It disappears from product forms and lists. The values products have are kept, and restoring a version brings them back.',
      action: 'Retire',
    });
    if (confirmed) {
      await this.state.run(async () => this.show(await this.api.retire(field.id)));
    }
  }

  /** What a version's row may do: only managers, and never while a draft waits. */
  protected mayRestore(field: CustomField, version: CustomFieldVersion): boolean {
    return this.mayManage && !field.draft && version.status === 'SUPERSEDED';
  }

  protected optionRow(value = '', label = '') {
    return this.builder.group({
      value: [value, [Validators.required, Validators.pattern(OPTION_VALUE)]],
      label: [label, [Validators.required, Validators.pattern(/\S/), Validators.maxLength(100)]],
    });
  }

  private changes(): CustomFieldChanges {
    const value = this.form.getRawValue();
    const type = value.type;
    const number = type === 'INTEGER' || type === 'DECIMAL';
    const amount = (text: string) => (text.trim() ? Number(text.trim()) : null);
    return {
      label: value.label.trim(),
      description: value.description.trim() || null,
      type,
      required: value.required,
      position: value.position,
      listColumn: value.listColumn,
      maxLength: TEXT_LIMIT[type] ? value.maxLength : null,
      minimum: number ? amount(value.minimum) : null,
      maximum: number ? amount(value.maximum) : null,
      decimalPlaces: type === 'DECIMAL' ? value.decimalPlaces : null,
      options: type === 'CHOICE' ? value.options.map((option) => ({ ...option })) : [],
    };
  }

  /** Only the controls of the chosen type count. */
  private typeChanged(type: CustomFieldType): void {
    this.type.set(type);
    const { maxLength, minimum, maximum, decimalPlaces, options } = this.form.controls;
    const enable = (control: AbstractControl, on: boolean) =>
      on ? control.enable({ emitEvent: false }) : control.disable({ emitEvent: false });
    const limit = TEXT_LIMIT[type];
    enable(maxLength, !!limit);
    if (limit) {
      maxLength.setValidators([Validators.required, Validators.min(1), Validators.max(limit)]);
      maxLength.updateValueAndValidity({ emitEvent: false });
    }
    const number = type === 'INTEGER' || type === 'DECIMAL';
    enable(minimum, number);
    enable(maximum, number);
    enable(decimalPlaces, type === 'DECIMAL');
    enable(options, type === 'CHOICE');
    if (type === 'CHOICE' && !options.length) {
      options.push(this.optionRow());
    }
  }

  private show(field: CustomField): void {
    this.field.set(field);
    this.fill(this.newest(field));
  }

  private fill(definition: CustomFieldDefinition): void {
    this.optionRows.clear({ emitEvent: false });
    for (const option of definition.options) {
      this.optionRows.push(this.optionRow(option.value, option.label), { emitEvent: false });
    }
    this.form.reset({
      key: definition.key,
      label: definition.label,
      description: definition.description ?? '',
      type: definition.type,
      required: definition.required,
      listColumn: definition.listColumn,
      position: definition.position,
      maxLength: definition.maxLength ?? 100,
      minimum: definition.minimum === null ? '' : String(definition.minimum),
      maximum: definition.maximum === null ? '' : String(definition.maximum),
      decimalPlaces: definition.decimalPlaces ?? 2,
    });
    this.typeChanged(definition.type);
    this.form.controls.key.disable();
    if (!this.mayManage) {
      this.form.disable();
    }
  }

  private async load(id: string | undefined): Promise<void> {
    this.typeChanged('TEXT');
    await this.state.run(async () => {
      const [entities, field] = await Promise.all([
        this.api.entities(),
        id ? this.api.get(id) : Promise.resolve(undefined),
      ]);
      this.entities.set(entities);
      if (field) {
        this.show(field);
      }
    });
  }

  private async confirm(data: ConfirmDialogData): Promise<boolean> {
    const dialog = this.dialog.open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, {
      data,
    });
    return !!(await firstValueFrom(dialog.afterClosed()));
  }
}
