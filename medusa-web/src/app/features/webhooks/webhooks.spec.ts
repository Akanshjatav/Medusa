import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { createAppConfig } from '../../app.config';
import { TokenStore } from '../../core/auth/token-store';

const API = 'https://api.example/api/v1';
const HOOKS = '/platform/webhooks';
const USER = {
  id: '1',
  username: 'sam',
  email: 'sam@example.com',
  organization: { id: '2', code: 'acme', name: 'Acme Ltd' },
  roles: ['admin'],
  permissions: ['platform.webhook.manage'],
  passwordChangeRequired: false,
};
const EVENTS = [
  {
    type: 'procurement.goods-receipt.posted',
    description: 'A goods receipt was posted',
    moduleId: 'medusa-procurement',
  },
  {
    type: 'sales.return.posted',
    description: 'A customer return was posted',
    moduleId: 'medusa-sales',
  },
];
const HOOK = {
  id: 'w1',
  name: 'Partner ERP',
  url: 'https://erp.example.com/medusa',
  events: ['sales.return.posted'],
  active: true,
  secret: null,
  failedDeliveries: 1,
  createdAt: '2026-12-24T01:00:00Z',
  updatedAt: '2026-12-24T01:00:00Z',
};
const FAILED = {
  id: 'd1',
  eventId: 'e1',
  eventType: 'sales.return.posted',
  occurredAt: '2026-12-24T01:00:00Z',
  status: 'FAILED',
  attempts: 8,
  statusCode: 500,
  responseMs: 42,
  lastError: 'The answer was HTTP 500',
  responseExcerpt: 'oops',
  nextAttemptAt: '2026-12-24T02:00:00Z',
  finishedAt: '2026-12-24T01:30:00Z',
};

describe('the webhook pages', () => {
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
  const request = (path: string, method = 'GET') =>
    vi.waitFor(() => http.expectOne({ url: `${API}${path}`, method }), { timeout: 5000 });

  function button(label: string) {
    return vi.waitFor(() => {
      const found = Array.from(document.querySelectorAll('button')).find(
        (b) => b.textContent.trim() === label && !b.disabled,
      );
      expect(found, `button ${label}`).toBeDefined();
      return found!;
    });
  }

  async function open(path: string) {
    TestBed.inject(TokenStore).set('token-1', new Date(Date.now() + 60_000).toISOString());
    const start = harness.navigateByUrl(path);
    (await request('/auth/me')).flush(USER);
    (await request('/platform/navigation')).flush([]);
    await start;
  }

  it('lists webhooks with their failures', async () => {
    await open('/admin/webhooks');
    (await request(HOOKS)).flush([HOOK]);
    await vi.waitFor(() => expect(text()).toContain('Partner ERP'));
    expect(text()).toContain('https://erp.example.com/medusa');
    expect(text()).toContain('New webhook');
  });

  it('creates a webhook and shows its secret once', async () => {
    await open('/admin/webhooks/new');
    (await request(`${HOOKS}/events`)).flush(EVENTS);
    await vi.waitFor(() => expect(text()).toContain('A customer return was posted'));
    const inputs = document.querySelectorAll<HTMLInputElement>('app-webhook input[matinput]');
    inputs[0].value = 'Partner ERP';
    inputs[0].dispatchEvent(new Event('input'));
    inputs[1].value = 'https://erp.example.com/medusa';
    inputs[1].dispatchEvent(new Event('input'));

    (await button('Create webhook')).click();
    await vi.waitFor(() => expect(text()).toContain('Choose at least one event.'));
    http.expectNone(`${API}${HOOKS}`);

    Array.from(document.querySelectorAll<HTMLElement>('mat-checkbox'))
      .find((box) => box.textContent.includes('sales.return.posted'))!
      .querySelector('input')!
      .click();
    (await button('Create webhook')).click();
    const create = await request(HOOKS, 'POST');
    expect(create.request.body).toEqual({
      name: 'Partner ERP',
      url: 'https://erp.example.com/medusa',
      active: true,
      events: ['sales.return.posted'],
    });
    create.flush(
      { ...HOOK, failedDeliveries: 0, secret: 'whsec_abc' },
      { status: 201, statusText: 'Created' },
    );
    await vi.waitFor(() => expect(url()).toBe('/admin/webhooks/w1'));
    (await request(`${HOOKS}/events`)).flush(EVENTS);
    (await request(`${HOOKS}/w1`)).flush({ ...HOOK, failedDeliveries: 0 });
    (await request(`${HOOKS}/w1/deliveries`)).flush([]);
    await vi.waitFor(() => expect(text()).toContain('Nothing was sent yet.'));
    expect(text()).toContain('whsec_abc');
    expect(text()).toContain('It is not shown again.');
  });

  it('shows the delivery log and sends a failed delivery again', async () => {
    await open('/admin/webhooks/w1');
    (await request(`${HOOKS}/events`)).flush(EVENTS);
    (await request(`${HOOKS}/w1`)).flush(HOOK);
    (await request(`${HOOKS}/w1/deliveries`)).flush([FAILED]);
    await vi.waitFor(() => expect(text()).toContain('The answer was HTTP 500'));
    expect(text()).toContain('HTTP 500, 42 ms');
    expect(text()).not.toContain('whsec_');

    (await button('Try again')).click();
    (await request(`${HOOKS}/w1/deliveries/d1/retry`, 'POST')).flush(null);
    (await request(`${HOOKS}/w1/deliveries`)).flush([
      { ...FAILED, status: 'DELIVERED', attempts: 1, statusCode: 200, lastError: null },
    ]);
    (await request(`${HOOKS}/w1`)).flush({ ...HOOK, failedDeliveries: 0 });
    await vi.waitFor(() => expect(text()).toContain('Delivered'));
    expect(text()).not.toContain('Try again');
  });
});
