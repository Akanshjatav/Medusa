import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ApplicationRef } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { createAppConfig } from '../../app.config';
import { TokenStore } from '../../core/auth/token-store';

const API = 'https://api.example/api/v1';
const ENTRIES = [
  {
    moduleId: 'medusa-rules',
    moduleName: 'Business rules',
    routeKey: 'rules.rules',
    label: 'Business rules',
  },
];
const POINTS = [
  {
    key: 'procurement.purchase-order.submit',
    name: 'Submitting a purchase order',
    moduleId: 'medusa-procurement',
    facts: [{ key: 'total', label: 'Order total', type: 'NUMBER' }],
    actions: ['REFUSE'],
  },
];
const RULE = {
  id: 'r1',
  key: 'big-orders',
  name: 'Big orders',
  description: null,
  point: 'procurement.purchase-order.submit',
  pointName: 'Submitting a purchase order',
  pointAvailable: true,
  priority: 10,
  active: true,
  condition: { fact: 'total', operator: 'GT', value: 5000 },
  action: 'REFUSE',
  role: null,
  message: 'Orders over 5000 need a contract.',
  createdAt: '2026-12-23T10:00:00Z',
  updatedAt: '2026-12-23T10:00:00Z',
};
const HISTORY = [
  {
    event: 'CREATED',
    actor: 'admin',
    at: '2026-12-23T10:00:00Z',
    rule: { priority: 10, condition: null },
  },
  {
    event: 'ACTIVATED',
    actor: 'admin',
    at: '2026-12-23T10:05:00Z',
    rule: { priority: 10, condition: null },
  },
];

describe('the rules module', () => {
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

  it('lists every rule when no filter is chosen', async () => {
    await login(['rules.read']);
    await go('/apps/rules');
    (await request('/rules/points')).flush(POINTS);
    (await request('/rules?page=0&size=20')).flush(page([RULE]));
    await vi.waitFor(() => expect(text()).toContain('Big orders'));
    expect(text()).toContain('When Order total is more than 5000');
    expect(text()).not.toContain('New rule');
  });

  it('makes a rule switched off, with its condition', async () => {
    await login(['rules.read', 'rules.manage']);
    await go('/apps/rules/new');
    (await request('/rules/points')).flush(POINTS);
    await vi.waitFor(() => expect(text()).toContain('New business rule'));
    await stable();
    await choose('mat-select[formcontrolname="point"]', 'Submitting a purchase order');
    type(document.querySelector('input[formcontrolname="name"]')!, 'Big orders');
    type(
      document.querySelector('input[formcontrolname="message"]')!,
      'Orders over 5000 need a contract.',
    );
    (await button('+ Comparison')).click();
    await stable();
    type(
      Array.from(document.querySelectorAll<HTMLInputElement>('app-condition-editor input')).at(-1)!,
      '5000',
    );
    (await button('Create, switched off')).click();
    const create = await request('/rules');
    expect(create.request.body).toEqual({
      key: 'big-orders',
      point: 'procurement.purchase-order.submit',
      name: 'Big orders',
      description: null,
      priority: 10,
      condition: { fact: 'total', operator: 'GE', value: '5000' },
      action: 'REFUSE',
      role: null,
      message: 'Orders over 5000 need a contract.',
    });
    create.flush({ ...RULE, active: false });
    await navigation();
    await vi.waitFor(() => expect(url()).toBe('/apps/rules/r1'));
    (await request('/rules/points')).flush(POINTS);
    (await request('/rules/r1')).flush({ ...RULE, active: false });
    (await request('/rules/r1/history')).flush(HISTORY.slice(0, 1));
    await vi.waitFor(() => expect(text()).toContain('Created by admin'));
  });

  it('locks a rule that is on, switches it off, and tries it', async () => {
    await login(['rules.read', 'rules.manage']);
    await go('/apps/rules/r1');
    (await request('/rules/points')).flush(POINTS);
    (await request('/rules/r1')).flush(RULE);
    (await request('/rules/r1/history')).flush(HISTORY);
    await vi.waitFor(() => expect(text()).toContain('The rule is on, so it cannot change.'));
    await vi.waitFor(() => expect(text()).toContain('Switched on by admin'));
    expect(text()).not.toContain('Save');
    expect(text()).toContain('Order total');
    type(document.querySelector<HTMLInputElement>('.try input')!, '6000');
    (await button('Try')).click();
    const trial = await request('/rules/r1/try');
    expect(trial.request.body).toEqual({ facts: { total: '6000' } });
    trial.flush({ matches: true });
    await vi.waitFor(() => expect(text()).toContain('The rule applies.'));
    (await button('Switch off')).click();
    const off = await request('/rules/r1/deactivate');
    off.flush({ ...RULE, active: false });
    (await request('/rules/r1/history')).flush(HISTORY);
    await vi.waitFor(() => expect(text()).toContain('Save'));
    expect(text()).toContain('is more than');
  });
});
