import { FormControl, ValidatorFn, Validators } from '@angular/forms';
import { Setting, SettingScope } from './settings-api';

export interface SettingOption {
  readonly value: string;
  readonly label: string;
}

/** One setting on the page. An empty control means that no value is set in this scope. */
export interface SettingField {
  readonly setting: Setting;
  readonly control: FormControl<string>;
  /** The choices of a drop-down list; empty for a text field. */
  readonly options: readonly SettingOption[];
  /** What applies while the control is empty. */
  readonly fallback: string;
  readonly problem: string;
}

/** Builds the field. The backend checks every value again. */
export function createField(
  setting: Setting,
  scope: SettingScope,
  editable: boolean,
): SettingField {
  const value = storedValue(setting, scope);
  const inherited =
    scope === 'PLATFORM' ? setting.defaultValue : (setting.platformValue ?? setting.defaultValue);
  const control = new FormControl(
    { value, disabled: !editable },
    { nonNullable: true, validators: validators(setting, scope) },
  );
  return {
    setting,
    control,
    options: options(setting),
    fallback: inherited === null ? 'Not set' : `Not set, so ${display(setting, inherited)} is used`,
    problem: problem(setting),
  };
}

function storedValue(setting: Setting, scope: SettingScope): string {
  return (scope === 'PLATFORM' ? setting.platformValue : setting.organizationValue) ?? '';
}

function display(setting: Setting, value: string): string {
  return options(setting).find((option) => option.value === value)?.label ?? value;
}

function options(setting: Setting): SettingOption[] {
  if (setting.type === 'BOOLEAN') {
    return [
      { value: 'true', label: 'Yes' },
      { value: 'false', label: 'No' },
    ];
  }
  return setting.allowedValues.map((value) => ({ value, label: value }));
}

function validators(setting: Setting, scope: SettingScope): ValidatorFn[] {
  const result: ValidatorFn[] = [];
  if (scope === 'PLATFORM' && setting.required && setting.defaultValue === null) {
    result.push(Validators.required);
  }
  if (setting.type === 'INTEGER') {
    result.push(Validators.pattern(/^-?\d+$/));
  }
  if (setting.type === 'DECIMAL') {
    result.push(Validators.pattern(/^-?\d+(\.\d+)?$/));
  }
  if (setting.minimum !== null) {
    result.push(Validators.min(setting.minimum));
  }
  if (setting.maximum !== null) {
    result.push(Validators.max(setting.maximum));
  }
  if (setting.maxLength !== null) {
    result.push(Validators.maxLength(setting.maxLength));
  }
  return result;
}

function problem({ type, minimum, maximum, maxLength }: Setting): string {
  if (type === 'INTEGER' || type === 'DECIMAL') {
    const kind = type === 'INTEGER' ? 'a whole number' : 'a number';
    if (minimum !== null && maximum !== null) {
      return `Enter ${kind} from ${minimum} to ${maximum}.`;
    }
    if (minimum !== null) {
      return `Enter ${kind} of at least ${minimum}.`;
    }
    return maximum !== null ? `Enter ${kind} of at most ${maximum}.` : `Enter ${kind}.`;
  }
  return maxLength !== null ? `Enter at most ${maxLength} characters.` : 'Enter a value.';
}
