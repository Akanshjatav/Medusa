import { TestRequest } from '@angular/common/http/testing';
import { CHOICES_SHOWN } from './choice-field';

/** What a test of a page with a choice field gives the helpers below. */
export interface ChoiceTest {
  /** Waits for the one request to this path under /api/v1. */
  request(path: string): Promise<TestRequest>;
  stable(): Promise<unknown>;
}

/** The search a choice field sends; only active ones unless all. */
export function choiceSearch(path: string, text = '', all = false): string {
  const active = all ? '' : '&active=true';
  return `${path}?page=0&size=${CHOICES_SHOWN}&sort=code&direction=asc${active}&search=${encodeURIComponent(text)}`;
}

/** The input of the choice field with this label. */
export function choiceInput(label: string, root: ParentNode = document): HTMLInputElement {
  const field = Array.from(root.querySelectorAll('app-choice-field')).find(
    (found) => found.querySelector('mat-label')?.textContent.trim() === label,
  );
  if (!field) {
    throw new Error(`No choice field ${label}`);
  }
  return field.querySelector('input')!;
}

/** Opens the field, answers its search with these items, and clicks the option with this text. */
export async function pickChoice(
  test: ChoiceTest,
  label: string,
  path: string,
  items: readonly unknown[],
  option: string,
  { all = false, root = document as ParentNode } = {},
): Promise<void> {
  const input = choiceInput(label, root);
  input.dispatchEvent(new Event('focus'));
  input.dispatchEvent(new Event('focusin'));
  (await test.request(choiceSearch(path, '', all))).flush({
    items,
    page: 0,
    size: CHOICES_SHOWN,
    totalItems: items.length,
  });
  await test.stable();
  const found = await vi.waitFor(() => {
    const match = Array.from(document.querySelectorAll<HTMLElement>('mat-option')).find(
      (candidate) => candidate.textContent.trim() === option,
    );
    expect(match, `option ${option}`).toBeDefined();
    return match!;
  });
  found.click();
  await test.stable();
  input.dispatchEvent(new Event('blur'));
}
