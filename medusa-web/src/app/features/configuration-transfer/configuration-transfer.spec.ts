import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ApplicationRef } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { RouterTestingHarness } from '@angular/router/testing';
import { createAppConfig } from '../../app.config';
import { TokenStore } from '../../core/auth/token-store';

const API = 'https://api.example/api/v1';
const TRANSFER = '/platform/configuration-transfer';
const EXPORT = 'platform.configuration.export';
const IMPORT = 'platform.configuration.import';

function plan(
  items: { kind: string; name: string; action: string; detail?: string }[],
  changes = {},
) {
  const blocked = items.some((item) => item.action === 'BLOCKED');
  return {
    sourceInstance: 'acme-test',
    exportedAt: '2026-12-22T10:00:00Z',
    applicable: !blocked,
    applied: false,
    items: items.map((item) => ({ detail: null, ...item })),
    ...changes,
  };
}

describe('the configuration transfer page', () => {
  let http: HttpTestingController;
  let harness: RouterTestingHarness;

  beforeEach(async () => {
    sessionStorage.clear();
    TestBed.configureTestingModule({
      providers: [
        ...createAppConfig({ apiBaseUrl: 'https://api.example', instanceName: 'Acme' }).providers,
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    harness = await RouterTestingHarness.create();
  });

  afterEach(() => {
    http.verify();
    vi.restoreAllMocks();
  });

  const text = () => document.body.textContent;
  const stable = () => TestBed.inject(ApplicationRef).whenStable();
  const request = (path: string) =>
    vi.waitFor(() => http.expectOne(`${API}${path}`), { timeout: 5000 });

  async function open(permissions: string[]) {
    TestBed.inject(TokenStore).set('token-1', new Date(Date.now() + 60_000).toISOString());
    const start = harness.navigateByUrl('/');
    (await request('/auth/me')).flush({
      id: '1',
      username: 'sam',
      email: 'sam@example.com',
      organization: { id: '2', code: 'acme', name: 'Acme Ltd' },
      roles: [],
      permissions,
    });
    (await request('/platform/navigation')).flush([]);
    await start;
    const link = await vi.waitFor(() => {
      const found = Array.from(document.querySelectorAll('a')).find(
        (a) => a.textContent.trim() === 'Configuration transfer',
      );
      expect(found).toBeDefined();
      return found!;
    });
    link.click();
    await vi.waitFor(() =>
      expect(document.querySelector('app-configuration-transfer')).toBeTruthy(),
    );
    await stable();
  }

  function button(label: string, enabled = true) {
    return vi.waitFor(() => {
      const found = Array.from(document.querySelectorAll('button')).find(
        (b) => b.textContent.trim() === label && b.disabled !== enabled,
      );
      expect(found, `button ${label}`).toBeDefined();
      return found!;
    });
  }

  async function choose(name: string, content: string) {
    const input = document.querySelector<HTMLInputElement>('input[type="file"]')!;
    Object.defineProperty(input, 'files', {
      configurable: true,
      value: [new File([content], name, { type: 'application/json' })],
    });
    input.dispatchEvent(new Event('change'));
  }

  it('exports a file and imports one after a preview', async () => {
    const created = vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:file');
    vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => undefined);
    const clicked = vi.spyOn(HTMLAnchorElement.prototype, 'click');
    await open([EXPORT, IMPORT]);

    (await button('Export configuration')).click();
    (await request(`${TRANSFER}/export`)).flush('{"content":{}}', {
      headers: {
        'Content-Disposition': 'attachment; filename="medusa-configuration-acme-dev.json"',
      },
    });
    await vi.waitFor(() => expect(created).toHaveBeenCalled());
    const download = clicked.mock.contexts.at(-1) as HTMLAnchorElement;
    expect(download.download).toBe('medusa-configuration-acme-dev.json');

    // A blocked item: nothing can be applied.
    await choose('first.json', 'FIRST');
    const first = await request(`${TRANSFER}/preview`);
    expect(first.request.body).toBe('FIRST');
    first.flush(
      plan([
        { kind: 'CUSTOM_FIELD', name: 'Product · Size', action: 'CREATE' },
        {
          kind: 'CUSTOM_FIELD',
          name: 'Product · Colour',
          action: 'BLOCKED',
          detail: 'It has a draft.',
        },
      ]),
    );
    await vi.waitFor(() => expect(text()).toContain('Nothing can be imported'));
    const rows = () =>
      Array.from(document.querySelectorAll('tr.mat-mdc-row')).map((row) => row.textContent.trim());
    expect(rows()[0]).toContain('Blocked');
    expect(rows()[0]).toContain('It has a draft.');
    expect(text()).toContain('From acme-test');
    await button('Apply all changes', false);

    // A good one: unchanged items are hidden until asked for.
    await choose('second.json', 'SECOND');
    (await request(`${TRANSFER}/preview`)).flush(
      plan([
        {
          kind: 'SETTING',
          name: 'medusa-sample · pageSize',
          action: 'UPDATE',
          detail: 'From 5 to 9',
        },
        { kind: 'SAVED_VIEW', name: 'Red tools', action: 'UNCHANGED' },
      ]),
    );
    await vi.waitFor(() => expect(rows()).toHaveLength(1));
    expect(text()).toContain('1 changed');
    expect(text()).toContain('1 unchanged');
    document.querySelector<HTMLInputElement>('mat-checkbox input')!.click();
    await vi.waitFor(() => expect(rows()).toHaveLength(2));

    (await button('Apply all changes')).click();
    const confirm = await vi.waitFor(() => {
      const found = Array.from(
        document.querySelectorAll<HTMLButtonElement>('mat-dialog-actions button:last-child'),
      ).at(-1);
      expect(found?.textContent.trim()).toBe('Apply');
      return found!;
    });
    await stable();
    confirm.click();
    const applying = await request(`${TRANSFER}/import`);
    expect(applying.request.body).toBe('SECOND');
    applying.flush(
      plan([{ kind: 'SETTING', name: 'medusa-sample · pageSize', action: 'UPDATE' }], {
        applied: true,
      }),
    );
    await vi.waitFor(() => expect(text()).toContain('Applied. 1 change was made.'));
    expect(text()).not.toContain('Apply all changes');
  }, 30_000);

  it('shows only export to someone who may not import', async () => {
    await open([EXPORT]);
    expect(text()).toContain('Export configuration');
    expect(text()).not.toContain('Choose file');
  });
});
