import { Component, input } from '@angular/core';
import {
  AbstractControl,
  FormControl,
  FormGroup,
  ReactiveFormsModule,
  ValidationErrors,
  ValidatorFn,
  Validators,
} from '@angular/forms';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { CustomFieldDefinition, CustomValues } from './custom-fields';

/** Text for text fields, numbers and dates; a value or '' for drop-downs; true, false or null for yes/no. */
export type CustomInput = string | boolean | null;
export type CustomFieldGroup = FormGroup<Record<string, FormControl<CustomInput>>>;

/**
 * Controls for the published fields, with the backend's rules where the browser can check them.
 * The backend checks everything again and its message is shown when it disagrees.
 */
export function customFieldGroup(
  fields: readonly CustomFieldDefinition[],
  values: CustomValues = {},
): CustomFieldGroup {
  const controls: Record<string, FormControl<CustomInput>> = {};
  for (const field of fields) {
    const value = values[field.key];
    const start: CustomInput =
      field.type === 'BOOLEAN'
        ? typeof value === 'boolean'
          ? value
          : null
        : value === undefined
          ? ''
          : String(value);
    controls[field.key] = new FormControl<CustomInput>(start, validators(field));
  }
  return new FormGroup(controls);
}

/** The values to send: every published field, with blanks left out so they are cleared. */
export function customValues(group: CustomFieldGroup): Record<string, string | boolean> {
  const values: Record<string, string | boolean> = {};
  for (const [key, control] of Object.entries(group.controls)) {
    const value = control.value;
    if (typeof value === 'boolean') {
      values[key] = value;
    } else if (typeof value === 'string' && value.trim()) {
      values[key] = value.trim();
    }
  }
  return values;
}

/** What a field accepts, as a hint under it. */
export function hint(field: CustomFieldDefinition): string {
  const range = (): string => {
    const { minimum: low, maximum: high } = field;
    if (low !== null && high !== null) return `From ${low} to ${high}.`;
    if (low !== null) return `At least ${low}.`;
    if (high !== null) return `At most ${high}.`;
    return '';
  };
  switch (field.type) {
    case 'TEXT':
    case 'LONG_TEXT':
      return `Up to ${field.maxLength} characters.`;
    case 'INTEGER':
      return `A whole number. ${range()}`.trim();
    case 'DECIMAL':
      return `Up to ${field.decimalPlaces} decimal places. ${range()}`.trim();
    default:
      return '';
  }
}

function validators(field: CustomFieldDefinition): ValidatorFn[] {
  const list: ValidatorFn[] = [];
  if (field.required) {
    // Validators.required also marks the field with a star; text must hold more than spaces.
    list.push(Validators.required);
    if (field.type !== 'BOOLEAN') {
      list.push(requiredText);
    }
  }
  if (field.maxLength) {
    list.push(Validators.maxLength(field.maxLength));
  }
  if (field.type === 'INTEGER' || field.type === 'DECIMAL') {
    list.push(number(field));
  }
  return list;
}

function requiredText(control: AbstractControl): ValidationErrors | null {
  return typeof control.value === 'string' && control.value.trim() ? null : { required: true };
}

function number(field: CustomFieldDefinition): ValidatorFn {
  const places = field.type === 'INTEGER' ? 0 : (field.decimalPlaces ?? 0);
  const pattern = new RegExp(`^\\s*-?\\d{1,15}${places ? `(\\.\\d{1,${places}})?` : ''}\\s*$`);
  return (control) => {
    const text = typeof control.value === 'string' ? control.value : '';
    if (!text.trim()) {
      return null;
    }
    if (!pattern.test(text)) {
      return { number: true };
    }
    const value = Number(text);
    if (
      (field.minimum !== null && value < field.minimum) ||
      (field.maximum !== null && value > field.maximum)
    ) {
      return { range: true };
    }
    return null;
  };
}

/** The "Additional details" inputs of a form, one for each published field, in their order. */
@Component({
  imports: [MatFormFieldModule, MatInputModule, MatSelectModule, ReactiveFormsModule],
  selector: 'app-custom-field-inputs',
  template: `
    <ng-container [formGroup]="group()">
      @for (field of fields(); track field.key) {
        <mat-form-field appearance="outline" [attr.data-field]="field.key">
          <mat-label>{{ field.label }}</mat-label>
          @switch (field.type) {
            @case ('LONG_TEXT') {
              <textarea matInput rows="3" [formControlName]="field.key"></textarea>
            }
            @case ('BOOLEAN') {
              <mat-select [formControlName]="field.key">
                @if (!field.required) {
                  <mat-option [value]="null">Not set</mat-option>
                }
                <mat-option [value]="true">Yes</mat-option>
                <mat-option [value]="false">No</mat-option>
              </mat-select>
            }
            @case ('CHOICE') {
              <mat-select [formControlName]="field.key">
                @if (!field.required) {
                  <mat-option value="">Not set</mat-option>
                }
                @for (option of field.options; track option.value) {
                  <mat-option [value]="option.value">{{ option.label }}</mat-option>
                }
              </mat-select>
            }
            @case ('DATE') {
              <input matInput type="date" [formControlName]="field.key" />
            }
            @case ('INTEGER') {
              <input
                matInput
                inputmode="numeric"
                autocomplete="off"
                [formControlName]="field.key"
              />
            }
            @case ('DECIMAL') {
              <input
                matInput
                inputmode="decimal"
                autocomplete="off"
                [formControlName]="field.key"
              />
            }
            @default {
              <input matInput autocomplete="off" [formControlName]="field.key" />
            }
          }
          <mat-hint>{{ field.description ?? hint(field) }}</mat-hint>
          <mat-error>{{ error(field) }}</mat-error>
        </mat-form-field>
      }
    </ng-container>
  `,
  styles: `
    :host {
      display: contents;
    }
  `,
})
export class CustomFieldInputs {
  readonly fields = input.required<readonly CustomFieldDefinition[]>();
  readonly group = input.required<CustomFieldGroup>();

  protected readonly hint = hint;

  protected error(field: CustomFieldDefinition): string {
    const errors = this.group().controls[field.key]?.errors ?? {};
    if (errors['required']) return `${field.label} is required.`;
    if (errors['maxlength']) return `Use at most ${field.maxLength} characters.`;
    if (errors['number'])
      return field.type === 'INTEGER'
        ? 'Enter a whole number.'
        : `Enter a number with at most ${field.decimalPlaces} decimal places.`;
    if (errors['range']) return hint(field);
    return '';
  }
}
