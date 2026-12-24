import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ApplicationRef } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { createAppConfig } from '../../app.config';
import { TokenStore } from '../../core/auth/token-store';
import { choiceSearch } from '../../core/ui/choice-field.testing';

const API = 'https://api.example/api/v1';
const MAIN = { id: 'w1', code: 'MAIN', name: 'Main warehouse', active: true };
const WAREHOUSE_OPTIONS = choiceSearch('/warehouse/warehouses');
const HAMMER = { id: 'p1', code: 'HAM', name: 'Hammer', active: true };
const SAW = { id: 'p2', code: 'SAW', name: 'Saw', active: true };
const PCS = { id: 'u1', code: 'PCS', name: 'Piece' };
const READ = 'planning.read';
const MANAGE = 'planning.manage';
const REQUEST = 'procurement.requisition.manage';
const ENTRIES = ['suggestions', 'plans'].map((key) => ({
  moduleId: 'medusa-planning',
  moduleName: 'Planning',
  routeKey: `planning.${key}`,
  label: key,
}));
const suggestion = (product: object, quantity: number, short: boolean) => ({
  product,
  unit: PCS,
  minimum: 5,
  reorderPoint: 10,
  maximum: 30,
  available: 30 - quantity,
  onOrder: 0,
  requested: 0,
  projected: 30 - quantity,
  belowMinimum: short,
  quantity,
  neededBy: '2026-12-30',
});
const SUGGESTIONS = {
  warehouse: MAIN,
  today: '2026-12-23',
  plans: 3,
  items: [suggestion(SAW, 28, true), suggestion(HAMMER, 22, false)],
};
const PLAN = {
  warehouse: MAIN,
  product: HAMMER,
  unit: PCS,
  minimum: 5,
  reorderPoint: 10,
  maximum: 30,
  leadTimeDays: 7,
  updatedAt: '2026-12-22T10:00:00Z',
  updatedBy: '1',
  version: 0,
};

/** Uses the registry that the real application uses, so this also checks the registration. */
describe('the planning module', () => {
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
  const navigation = async () => (await request('/platform/navigation')).flush(ENTRIES);

  async function login(permissions: string[]) {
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
  }

  async function go(address: string) {
    const done = harness.navigateByUrl(address);
    await navigation();
    await done;
  }

  function button(label: string, within = document.body) {
    return vi.waitFor(() => {
      const found = Array.from(within.querySelectorAll('button')).find(
        (b) => (b.ariaLabel ?? b.textContent.trim()) === label && !b.disabled,
      );
      expect(found, `button ${label}`).toBeDefined();
      return found!;
    });
  }

  const dialog = () =>
    vi.waitFor(() => {
      const found = document.querySelector<HTMLElement>('mat-dialog-container');
      expect(found, 'dialog').not.toBeNull();
      return found!;
    });

  function type(field: HTMLInputElement | HTMLTextAreaElement, value: string) {
    field.value = value;
    field.dispatchEvent(new Event('input'));
  }

  async function choose(select: string, option: string) {
    document.querySelector<HTMLElement>(`${select} .mat-mdc-select-trigger`)!.click();
    await stable();
    const match = await vi.waitFor(() => {
      const found = Array.from(document.querySelectorAll<HTMLElement>('mat-option')).find(
        (o) => o.textContent.trim() === option,
      );
      expect(found, `option ${option}`).toBeDefined();
      return found!;
    });
    match.click();
    await stable();
  }

  async function openSuggestions(permissions: string[]) {
    await login(permissions);
    await go('/apps/planning/suggestions');
    (await request(WAREHOUSE_OPTIONS)).flush(page([MAIN]));
    (await request('/planning/suggestions?warehouseId=w1')).flush(SUGGESTIONS);
    await vi.waitFor(() => expect(text()).toContain('2 of 3 planned products to reorder'));
    await stable();
  }

  it('turns the chosen suggestions into one requisition', async () => {
    await openSuggestions([READ, MANAGE, REQUEST]);
    expect(text()).toContain('Short');
    expect(text()).toContain('28 PCS');
    document.querySelector<HTMLInputElement>('input[aria-label="Order HAM"]')!.click();
    await stable();
    (await button('Create requisition (1 selected)')).click();
    const reorder = await request('/planning/suggestions/requisition');
    expect(reorder.request.body).toEqual({ warehouseId: 'w1', productIds: ['p2'], note: null });
    reorder.flush({
      requisitionId: 'pr1',
      requisitionNumber: 'PR-00003',
      lines: [SUGGESTIONS.items[0]],
    });
    (await request('/planning/suggestions?warehouseId=w1')).flush({
      ...SUGGESTIONS,
      items: [SUGGESTIONS.items[1]],
    });
    await vi.waitFor(() => expect(text()).toContain('Made draft requisition PR-00003'));
    await vi.waitFor(() => expect(text()).toContain('1 of 3 planned products'));
  });

  it('offers no requisition without the permission to request purchases', async () => {
    await openSuggestions([READ, MANAGE]);
    expect(text()).not.toContain('Create requisition');
  });

  it('changes a plan, and checks the levels before saving', async () => {
    await login([READ, MANAGE]);
    await go('/apps/planning/plans');
    (await request(WAREHOUSE_OPTIONS)).flush(page([MAIN]));
    (await request('/planning/stock-plans?page=0&size=20')).flush(page([PLAN]));
    await vi.waitFor(() => expect(text()).toContain('7 days'));
    await stable();
    (await button('Edit')).click();
    const box = await dialog();
    await stable();
    const maximum = box.querySelector<HTMLInputElement>('[formcontrolname="maximum"]')!;
    type(maximum, '10');
    (await button('Save', box)).click();
    await vi.waitFor(() =>
      expect(box.textContent).toContain('The maximum must be above the reorder point.'),
    );
    type(maximum, '40');
    (await button('Save', box)).click();
    const change = await request('/planning/stock-plans/w1/p1');
    expect(change.request.method).toBe('PUT');
    expect(change.request.body).toEqual({
      minimum: 5,
      reorderPoint: 10,
      maximum: 40,
      leadTimeDays: 7,
    });
    change.flush({ ...PLAN, maximum: 40 });
    (await request('/planning/stock-plans?page=0&size=20')).flush(page([{ ...PLAN, maximum: 40 }]));
    await vi.waitFor(() => expect(text()).toContain('40 PCS'));
  });
});
