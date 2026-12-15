import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ApplicationRef } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { createAppConfig } from '../../app.config';
import { TokenStore } from '../../core/auth/token-store';

const API = 'https://api.example/api/v1';
const RECORDS = '/sample/records';
const FIRST = {
  id: 'r1',
  name: 'First',
  description: 'Line one',
  createdAt: '2026-12-13T10:00:00Z',
  createdBy: '1',
};
const SECOND = { ...FIRST, id: 'r2', name: 'Second', description: null, createdBy: '9' };

/** Uses the registry that the real application uses, so this also checks the registration. */
describe('the sample module', () => {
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

  afterEach(() => http.verify());

  const text = () => document.body.textContent;
  const url = () => TestBed.inject(Router).url;
  const stable = () => TestBed.inject(ApplicationRef).whenStable();
  const request = (path: string) =>
    vi.waitFor(() => http.expectOne(`${API}${path}`), { timeout: 5000 });
  const records = (items: unknown[], page = 0, totalItems = items.length) => ({
    items,
    page,
    size: 2,
    totalItems,
  });

  const list = (query = 'page=0&sort=createdAt&direction=desc') => request(`${RECORDS}?${query}`);

  const ENTRY = {
    moduleId: 'medusa-sample',
    moduleName: 'Sample',
    routeKey: 'sample.records',
    label: 'Sample records',
  };

  /** Goes to the dashboard first, as a user does, and then opens the records from the menu. */
  async function openRecords(
    items: unknown[],
    { permissions = ['sample.record.read', 'sample.record.create'], total = items.length } = {},
  ) {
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
    (await request('/platform/navigation')).flush([ENTRY]);
    await start;
    await vi.waitFor(() => expect(link('Sample records')).toBeDefined());
    link('Sample records')!.click();
    (await request('/platform/navigation')).flush([ENTRY]);
    (await list()).flush(records(items, 0, total));
    await vi.waitFor(() => expect(text()).not.toContain('Loading…'));
    await stable();
  }

  function link(label: string) {
    return Array.from(document.querySelectorAll('a')).find((a) => a.textContent.trim() === label);
  }

  function button(label: string) {
    return vi.waitFor(() => {
      const found = Array.from(document.querySelectorAll('button')).find(
        (b) => (b.ariaLabel ?? b.textContent.trim()) === label && !b.disabled,
      );
      expect(found, `button ${label}`).toBeDefined();
      return found!;
    });
  }

  function fill(name: string, description: string) {
    const fields = document.querySelectorAll<HTMLInputElement | HTMLTextAreaElement>(
      'app-sample-new-record input, app-sample-new-record textarea',
    );
    [name, description].forEach((value, index) => {
      fields[index].value = value;
      fields[index].dispatchEvent(new Event('input'));
    });
  }

  it('opens a record from the list', async () => {
    await openRecords([SECOND, FIRST]);
    expect(url()).toBe('/apps/sample/records');
    link('First')!.click();
    (await request('/platform/navigation')).flush([ENTRY]);
    (await request(`${RECORDS}/r1`)).flush(FIRST);

    await vi.waitFor(() => expect(text()).toContain('Line one'));
    expect(text()).toContain('by you');
    expect(url()).toBe('/apps/sample/records/r1');
  });

  it('says so when a record does not exist', async () => {
    await openRecords([FIRST]);
    const navigation = harness.navigateByUrl('/apps/sample/records/r9');
    (await request('/platform/navigation')).flush([ENTRY]);
    await navigation;
    (await request(`${RECORDS}/r9`)).flush(
      { code: 'NOT_FOUND', detail: 'There is no such record.' },
      { status: 404, statusText: 'Not Found' },
    );

    await vi.waitFor(() => expect(text()).toContain('There is no such record.'));
  });

  it('creates a record, or explains why it cannot', async () => {
    await openRecords([]);
    expect(text()).toContain('There are no records yet.');
    link('New record')!.click();
    (await request('/platform/navigation')).flush([ENTRY]);
    const submit = await button('Create record');
    await stable();
    fill('  ', '');
    submit.click();
    await vi.waitFor(() => expect(text()).toContain('Enter a name of at most 200 characters.'));
    http.expectNone(`${API}${RECORDS}`);

    fill('First', 'Line one');
    submit.click();
    (await request(RECORDS)).flush(
      { code: 'CONFLICT', detail: 'New records are turned off.' },
      { status: 409, statusText: 'Conflict' },
    );
    await vi.waitFor(() => expect(text()).toContain('New records are turned off.'));

    (await button('Create record')).click();
    const creation = await request(RECORDS);
    expect(creation.request.body).toEqual({ name: 'First', description: 'Line one' });
    creation.flush(FIRST);
    (await request('/platform/navigation')).flush([ENTRY]);
    (await request(`${RECORDS}/r1`)).flush(FIRST);
    await vi.waitFor(() => expect(text()).toContain('Line one'));
    expect(url()).toBe('/apps/sample/records/r1');
  });

  it('searches and sorts through the address', async () => {
    await openRecords([SECOND, FIRST]);
    const search = document.querySelector<HTMLInputElement>('[aria-label="Search records"]')!;
    search.value = ' fir ';
    search.dispatchEvent(new Event('input'));
    search.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }));
    (await list('page=0&sort=createdAt&direction=desc&search=fir')).flush(records([FIRST]));
    await vi.waitFor(() => expect(text()).toContain('1 record'));
    expect(url()).toBe('/apps/sample/records?search=fir');

    document.querySelector<HTMLElement>('th.mat-column-name')!.click();
    (await list('page=0&sort=name&direction=asc&search=fir')).flush(records([FIRST]));
    await vi.waitFor(() =>
      expect(url()).toBe('/apps/sample/records?search=fir&sort=name&direction=asc'),
    );

    search.value = 'nothing';
    search.dispatchEvent(new Event('input'));
    search.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }));
    (await list('page=0&sort=name&direction=asc&search=nothing')).flush(records([]));
    await vi.waitFor(() => expect(text()).toContain('No records match “nothing”.'));
  });

  it('keeps the page number in the address', async () => {
    await openRecords([SECOND, FIRST], { total: 3 });
    (await button('Next page')).click();
    (await list('page=1&sort=createdAt&direction=desc')).flush(
      records([{ ...FIRST, name: 'Oldest' }], 1, 3),
    );

    await vi.waitFor(() => expect(link('Oldest')).toBeDefined());
    expect(url()).toBe('/apps/sample/records?page=1');
  });

  it('offers no new record to a user who may only read', async () => {
    await openRecords([FIRST], { permissions: ['sample.record.read'] });

    expect(text()).not.toContain('New record');
  });
});
