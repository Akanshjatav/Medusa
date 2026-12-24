import { Component, provideZonelessChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Choice, ChoiceField, ChoiceSource } from './choice-field';

const ACME: Choice = { id: 's1', code: 'ACME', name: 'Acme Tools' };
const BOLT: Choice = { id: 's2', code: 'BOLT', name: 'Bolt and Nut' };

@Component({
  imports: [ChoiceField, ReactiveFormsModule],
  template: `
    <form [formGroup]="form" (ngSubmit)="form.markAllAsTouched()">
      <app-choice-field
        label="Supplier"
        noun="supplier"
        required
        [control]="control"
        [source]="source"
        (picked)="picked = $event"
      />
      <button type="submit">Save</button>
    </form>
  `,
})
class Host {
  readonly control = new FormControl('', { nonNullable: true, validators: [Validators.required] });
  readonly form = new FormGroup({ supplier: this.control });
  readonly searches: string[] = [];
  readonly source: ChoiceSource = {
    find: async (text) => {
      this.searches.push(text);
      const all = Array.from({ length: 130 }, (_, i) => ({
        id: `x${i}`,
        code: `X${String(i).padStart(3, '0')}`,
        name: `Supplier ${i}`,
      }));
      const matches = [ACME, BOLT, ...all].filter((c) =>
        `${c.code} ${c.name}`.toLowerCase().includes(text.toLowerCase()),
      );
      return { items: matches.slice(0, 20), totalItems: matches.length };
    },
    get: async (id) => [ACME, BOLT].find((c) => c.id === id)!,
  };
  picked: Choice | null | undefined;
}

describe('the choice field', () => {
  let fixture: ComponentFixture<Host>;
  let input: HTMLInputElement;

  beforeEach(async () => {
    TestBed.configureTestingModule({ providers: [provideZonelessChangeDetection()] });
    fixture = TestBed.createComponent(Host);
    await fixture.whenStable();
    input = fixture.nativeElement.querySelector('input');
  });

  const options = () =>
    Array.from(document.querySelectorAll<HTMLElement>('mat-option')).map((o) =>
      o.textContent.trim(),
    );

  it('shows the first matches, says when there are more, and narrows as you type', async () => {
    input.dispatchEvent(new Event('focus'));
    input.dispatchEvent(new Event('focusin'));
    await vi.waitFor(() => expect(options()).toContain('ACME · Acme Tools'));
    expect(fixture.componentInstance.searches).toEqual(['']);
    expect(options()).toHaveLength(21);
    expect(options().at(-1)).toBe('Showing 20 of 132. Type more to narrow the list.');

    input.value = 'bolt';
    input.dispatchEvent(new Event('input'));
    await vi.waitFor(() => expect(options()).toEqual(['BOLT · Bolt and Nut']));
    document.querySelector<HTMLElement>('mat-option')!.click();
    await fixture.whenStable();
    expect(fixture.componentInstance.control.value).toBe('s2');
    expect(fixture.componentInstance.picked).toEqual(BOLT);
    expect(input.value).toBe('BOLT · Bolt and Nut');

    input.value = 'nothing like it';
    input.dispatchEvent(new Event('input'));
    await vi.waitFor(() => expect(options()).toEqual(['No supplier found.']));
  });

  it('shows the label of an ID set from outside, and empties to none', async () => {
    fixture.componentInstance.control.setValue('s1');
    await vi.waitFor(() => expect(input.value).toBe('ACME · Acme Tools'));

    input.value = '';
    input.dispatchEvent(new Event('input'));
    input.dispatchEvent(new Event('blur'));
    await vi.waitFor(() => expect(fixture.componentInstance.control.value).toBe(''));
    expect(fixture.componentInstance.picked).toBeNull();
    await fixture.whenStable();
    expect(fixture.nativeElement.textContent).toContain('Choose a supplier from the list.');
  });

  it('shows that a choice is missing once the form is submitted', async () => {
    expect(fixture.nativeElement.textContent).not.toContain('Choose a supplier from the list.');
    fixture.nativeElement.querySelector('button').click();
    await fixture.whenStable();
    expect(fixture.nativeElement.textContent).toContain('Choose a supplier from the list.');
  });
});
