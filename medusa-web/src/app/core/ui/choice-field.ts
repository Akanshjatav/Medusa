import { HttpClient } from '@angular/common/http';
import {
  booleanAttribute,
  Component,
  computed,
  effect,
  input,
  OnDestroy,
  output,
  signal,
  untracked,
} from '@angular/core';
import {
  FormControl,
  ReactiveFormsModule,
  StatusChangeEvent,
  TouchedChangeEvent,
} from '@angular/forms';
import {
  MatAutocompleteModule,
  MatAutocompleteSelectedEvent,
} from '@angular/material/autocomplete';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { firstValueFrom } from 'rxjs';
import { errorMessage } from '../api/api-error';

/** Something to choose by code or name: a supplier, customer, warehouse or product. */
export interface Choice {
  readonly id: string;
  /** A reference to a deleted or hidden record may have no code or name. */
  readonly code: string | null;
  readonly name: string | null;
}

/** Finds choices, at most a page at a time, and looks one up by its ID. */
export interface ChoiceSource {
  find(text: string): Promise<{ readonly items: readonly Choice[]; readonly totalItems: number }>;
  get(id: string): Promise<Choice>;
}

/** How many matches a picker shows; typing more narrows them. */
export const CHOICES_SHOWN = 20;

/**
 * A source over a list endpoint with search, such as /api/v1/supplier/suppliers. Only active ones
 * are offered unless includeInactive; looking one up by ID also finds an inactive one, so old
 * documents still show it.
 */
export function listSource(
  http: HttpClient,
  url: string,
  { includeInactive = false } = {},
): ChoiceSource {
  const shown = { page: 0, size: CHOICES_SHOWN, sort: 'code', direction: 'asc' };
  return {
    find: (search) =>
      firstValueFrom(
        http.get<{ items: Choice[]; totalItems: number }>(url, {
          params: includeInactive ? { ...shown, search } : { ...shown, active: true, search },
        }),
      ),
    get: (id) => firstValueFrom(http.get<Choice>(`${url}/${encodeURIComponent(id)}`)),
  };
}

export function choiceLabel(choice: Choice | null | undefined): string {
  if (!choice) {
    return '';
  }
  return [choice.code, choice.name].filter(Boolean).join(' · ') || 'Not available';
}

/**
 * Picks one of many by typing part of its code or name (decision 62). The form control holds the
 * chosen ID, or '' for none, so forms and filters keep working with IDs. Focusing it with nothing
 * typed shows the first ones by code.
 */
@Component({
  imports: [MatAutocompleteModule, MatFormFieldModule, MatInputModule, ReactiveFormsModule],
  selector: 'app-choice-field',
  styles: `
    :host {
      display: block;
    }
    mat-form-field {
      width: 100%;
    }
  `,
  template: `
    <mat-form-field
      appearance="outline"
      [subscriptSizing]="filter() || compact() ? 'dynamic' : 'fixed'"
    >
      <mat-label>{{ label() }}</mat-label>
      <input
        matInput
        autocomplete="off"
        [placeholder]="filter() ? 'All' : 'Type a code or name'"
        [required]="required()"
        [formControl]="text"
        [matAutocomplete]="choices"
        (focus)="opened()"
        (input)="typed($any($event.target).value)"
        (blur)="left()"
      />
      <mat-autocomplete
        #choices="matAutocomplete"
        [displayWith]="display"
        (optionSelected)="chose($event)"
      >
        @if (filter() && control().value) {
          <mat-option [value]="null">All</mat-option>
        }
        @for (choice of found(); track choice.id) {
          <mat-option [value]="choice">{{ display(choice) }}</mat-option>
        }
        @if (message()) {
          <mat-option disabled>{{ message() }}</mat-option>
        }
      </mat-autocomplete>
      @if (hint()) {
        <mat-hint>{{ hint() }}</mat-hint>
      }
      @if (!filter()) {
        <mat-error>Choose {{ article() }} {{ noun() }} from the list.</mat-error>
      }
    </mat-form-field>
  `,
})
export class ChoiceField implements OnDestroy {
  /** Holds the chosen ID, or '' for none. */
  readonly control = input.required<FormControl<string>>();
  readonly source = input.required<ChoiceSource>();
  readonly label = input.required<string>();
  /** Singular, in lower case, for messages: "supplier". */
  readonly noun = input.required<string>();
  readonly required = input(false, { transform: booleanAttribute });
  readonly hint = input('');
  /** Room for a hint or error only when there is one, as in a row of fields. */
  readonly compact = input(false, { transform: booleanAttribute });
  /** A list filter: empty means all, and choosing reloads at once. */
  readonly filter = input(false, { transform: booleanAttribute });
  /** Shown at once for the control's ID, without a lookup; for a document being changed. */
  readonly known = input<Choice | null>(null);
  readonly picked = output<Choice | null>();

  protected readonly text = new FormControl<Choice | string | null>(null);
  protected readonly found = signal<readonly Choice[]>([]);
  protected readonly message = signal('');
  protected readonly display = choiceLabel;
  protected readonly article = computed(() => (/^[aeiou]/i.test(this.noun()) ? 'an' : 'a'));
  private chosen: Choice | null = null;
  private timer?: ReturnType<typeof setTimeout>;
  private latest = 0;
  private searched?: string;

  constructor() {
    // Show the label of an ID set from outside, such as a saved document or the address.
    effect((cleanup) => {
      const control = this.control();
      this.known();
      const subscription = control.valueChanges.subscribe((id) => void this.show(id));
      // The ID control's errors show on this field once it is touched, as when a form is sent.
      this.text.setValidators(() => (control.invalid ? { choice: true } : null));
      subscription.add(
        control.events.subscribe((event) => {
          if (event instanceof TouchedChangeEvent && event.touched) {
            this.text.markAsTouched();
          }
          if (event instanceof StatusChangeEvent || event instanceof TouchedChangeEvent) {
            this.text.updateValueAndValidity({ emitEvent: false });
          }
        }),
      );
      untracked(() => {
        void this.show(control.value);
        this.text.updateValueAndValidity({ emitEvent: false });
      });
      cleanup(() => subscription.unsubscribe());
    });
  }

  protected currentText(): string {
    return typeof this.text.value === 'string' ? this.text.value.trim() : '';
  }

  /** Searches when focused, unless the same text was searched already. */
  protected opened(): void {
    const text = this.currentText();
    if (this.searched !== text) {
      void this.search(text);
    }
  }

  protected typed(text: string): void {
    clearTimeout(this.timer);
    this.timer = setTimeout(() => void this.search(text.trim()), 300);
  }

  protected async search(text: string): Promise<void> {
    const request = ++this.latest;
    this.searched = text;
    try {
      const page = await this.source().find(text);
      if (request === this.latest) {
        this.found.set(page.items);
        const more = page.totalItems > page.items.length;
        this.message.set(
          page.totalItems
            ? more
              ? `Showing ${page.items.length} of ${page.totalItems}. Type more to narrow the list.`
              : ''
            : `No ${this.noun()} found.`,
        );
      }
    } catch (error) {
      if (request === this.latest) {
        this.searched = undefined;
        this.found.set([]);
        this.message.set(errorMessage(error));
      }
    }
  }

  protected chose(event: MatAutocompleteSelectedEvent): void {
    const choice = event.option.value as Choice | null;
    this.chosen = choice;
    this.text.setValue(choice);
    const control = this.control();
    control.setValue(choice?.id ?? '');
    control.markAsDirty();
    this.picked.emit(choice);
  }

  /** Typing without choosing: an empty field means none, anything else goes back to the choice. */
  protected left(): void {
    // Give a click on an option time to arrive first.
    setTimeout(() => {
      const control = this.control();
      control.markAsTouched();
      if (typeof this.text.value !== 'string') {
        return;
      }
      if (this.text.value.trim() === '' && control.value) {
        this.chosen = null;
        control.setValue('');
        control.markAsDirty();
        this.picked.emit(null);
      } else {
        this.text.setValue(this.chosen);
      }
    }, 200);
  }

  private async show(id: string): Promise<void> {
    if (!id) {
      this.chosen = null;
      this.text.setValue(null);
      return;
    }
    if (this.chosen?.id === id || this.useKnown(id)) {
      return;
    }
    // A page often sets the ID and the record it came from together; the record reaches this
    // field one change detection later. Wait for it before asking the server.
    await new Promise((resolve) => setTimeout(resolve));
    if (this.control().value !== id || this.chosen?.id === id || this.useKnown(id)) {
      return;
    }
    try {
      const choice = await this.source().get(id);
      if (this.control().value === id) {
        this.chosen = choice;
        this.text.setValue(choice);
      }
    } catch {
      this.chosen = { id, code: null, name: 'Not available' };
      this.text.setValue(this.chosen);
    }
  }

  private useKnown(id: string): boolean {
    const known = untracked(this.known);
    if (known?.id !== id) {
      return false;
    }
    this.chosen = known;
    this.text.setValue(known);
    return true;
  }

  ngOnDestroy(): void {
    clearTimeout(this.timer);
  }
}
