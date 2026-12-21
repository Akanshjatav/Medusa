import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ApplicationRef } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { createAppConfig } from '../../app.config';
import { TokenStore } from '../../core/auth/token-store';

const API = 'https://api.example/api/v1';
const WAREHOUSES = '/warehouse/warehouses';
const MAIN = {
  id: 'w1',
  code: 'MAIN',
  name: 'Main warehouse',
  description: 'Ground floor',
  active: true,
  createdAt: '2026-12-15T10:00:00Z',
  updatedAt: '2026-12-15T10:00:00Z',
  createdBy: '1',
};
const EAST = { ...MAIN, id: 'w2', code: 'EAST', name: 'East', description: null, active: false };
const ENTRY = {
  moduleId: 'medusa-warehouse',
  moduleName: 'Warehouse',
  routeKey: 'warehouse.warehouses',
  label: 'Warehouses',
};
const READ = 'warehouse.warehouse.read';
const MANAGE = 'warehouse.warehouse.manage';

/** Uses the registry that the real application uses, so this also checks the registration. */
describe('the warehouse module', () => {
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
  const page = (items: unknown[]) => ({ items, page: 0, size: 20, totalItems: items.length });
  const list = (query = '') =>
    request(`${WAREHOUSES}?page=0&size=20&sort=code&direction=asc${query}`);
  const navigation = async () => (await request('/platform/navigation')).flush([ENTRY]);

  /** Goes to the dashboard first, as a user does, and then opens the warehouses from the menu. */
  async function openWarehouses(items: unknown[], permissions = [READ, MANAGE]) {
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
    await navigation();
    await start;
    await vi.waitFor(() => expect(link('Warehouses')).toBeDefined());
    link('Warehouses')!.click();
    await navigation();
    (await list()).flush(page(items));
    await vi.waitFor(() => expect(text()).not.toContain('Loading…'));
    await stable();
  }

  async function openMain(permissions = [READ, MANAGE]) {
    await openWarehouses([MAIN], permissions);
    link('MAIN')!.click();
    await navigation();
    (await request(`${WAREHOUSES}/w1`)).flush(MAIN);
    await vi.waitFor(() => expect(text()).toContain('Ground floor'));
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

  function fields() {
    return document.querySelectorAll<HTMLInputElement | HTMLTextAreaElement>(
      'app-warehouse-form input, app-warehouse-form textarea',
    );
  }

  function fill(...values: string[]) {
    const all = fields();
    values.forEach((value, index) => {
      all[index].value = value;
      all[index].dispatchEvent(new Event('input'));
    });
  }

  it('lists warehouses and opens one', async () => {
    await openMain();
    expect(text()).toContain('MAIN · Main warehouse');
    expect(text()).toContain('by you');
    expect(url()).toBe('/apps/warehouse/warehouses/w1');
  });

  it('filters by status and searches through the address', async () => {
    await openWarehouses([EAST, MAIN]);
    expect(text()).toContain('2 warehouses');
    expect(text()).toContain('Inactive');

    (await button('Inactive')).click();
    (await list('&active=false')).flush(page([EAST]));
    await vi.waitFor(() => expect(url()).toBe('/apps/warehouse/warehouses?status=inactive'));

    const search = document.querySelector<HTMLInputElement>('[aria-label="Search code or name"]')!;
    search.value = 'zzz';
    search.dispatchEvent(new Event('input'));
    search.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }));
    (await list('&search=zzz&active=false')).flush(page([]));
    await vi.waitFor(() => expect(text()).toContain('No warehouses match “zzz”.'));

    (await button('All')).click();
    (await list('&search=zzz')).flush(page([]));
    await vi.waitFor(() => expect(url()).toBe('/apps/warehouse/warehouses?search=zzz'));
  });

  it('creates a warehouse, or explains why it cannot', async () => {
    await openWarehouses([]);
    expect(text()).toContain('Create the first one with New warehouse.');
    link('New warehouse')!.click();
    await navigation();
    const submit = await button('Create warehouse');
    await stable();
    fill('has space', 'Main', '');
    submit.click();
    await vi.waitFor(() => expect(text()).toContain('Use up to 20 letters'));
    http.expectNone(`${API}${WAREHOUSES}`);

    fill('main', 'Main warehouse', 'Ground floor');
    submit.click();
    (await request(WAREHOUSES)).flush(
      { code: 'CONFLICT', detail: 'Another warehouse already has this code.' },
      { status: 409, statusText: 'Conflict' },
    );
    await vi.waitFor(() => expect(text()).toContain('Another warehouse already has this code.'));

    (await button('Create warehouse')).click();
    const creation = await request(WAREHOUSES);
    expect(creation.request.body).toEqual({
      code: 'main',
      name: 'Main warehouse',
      description: 'Ground floor',
    });
    creation.flush(MAIN);
    await navigation();
    (await request(`${WAREHOUSES}/w1`)).flush(MAIN);
    await vi.waitFor(() => expect(text()).toContain('Ground floor'));
    expect(url()).toBe('/apps/warehouse/warehouses/w1');
  });

  it('edits the name but never the code', async () => {
    await openMain();
    link('Edit')!.click();
    await navigation();
    (await request(`${WAREHOUSES}/w1`)).flush(MAIN);
    const save = await button('Save changes');
    expect(fields()[0].disabled).toBe(true);
    expect(fields()[0].value).toBe('MAIN');

    fill('MAIN', 'Main hall', '');
    save.click();
    const update = await request(`${WAREHOUSES}/w1`);
    expect(update.request.method).toBe('PUT');
    expect(update.request.body).toEqual({ name: 'Main hall', description: '' });
    const renamed = { ...MAIN, name: 'Main hall', description: null };
    update.flush(renamed);
    await navigation();
    (await request(`${WAREHOUSES}/w1`)).flush(renamed);
    await vi.waitFor(() => expect(text()).toContain('No description.'));
    expect(url()).toBe('/apps/warehouse/warehouses/w1');
  });

  it('deactivates after confirmation and activates again', async () => {
    await openMain();
    (await button('Deactivate')).click();
    await vi.waitFor(() => expect(text()).toContain('Deactivate MAIN?'));
    const confirm = await vi.waitFor(() => {
      const found = document.querySelector<HTMLButtonElement>(
        'mat-dialog-actions button:last-child',
      );
      expect(found).toBeTruthy();
      return found!;
    });
    confirm.click();
    const deactivation = await request(`${WAREHOUSES}/w1/deactivate`);
    expect(deactivation.request.method).toBe('POST');
    deactivation.flush({ ...MAIN, active: false });
    await vi.waitFor(() => expect(text()).toContain('Inactive. It cannot be chosen for new work.'));

    (await button('Activate')).click();
    (await request(`${WAREHOUSES}/w1/activate`)).flush(MAIN);
    await button('Deactivate');
  });

  it('offers no changes to a user who may only read', async () => {
    await openMain([READ]);

    expect(text()).not.toContain('New warehouse');
    expect(link('Edit')).toBeUndefined();
    expect(text()).not.toContain('Deactivate');
  });
});
