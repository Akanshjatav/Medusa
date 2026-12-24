import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { RouterTestingHarness } from '@angular/router/testing';
import { createAppConfig } from '../../app.config';
import { TokenStore } from '../../core/auth/token-store';

const API = 'https://api.example/api/v1';
const DELIVERIES = '/platform/events/deliveries';
const USER = {
  id: '1',
  username: 'sam',
  email: 'sam@example.com',
  organization: { id: '2', code: 'acme', name: 'Acme Ltd' },
  roles: ['admin'],
  permissions: ['platform.event.read', 'platform.event.retry'],
  passwordChangeRequired: false,
};
const STUCK = {
  id: 'd1',
  eventId: 'e1',
  type: 'procurement.goods-receipt.posted',
  occurredAt: '2026-12-24T01:00:00Z',
  receiver: 'medusa-hooks:send',
  status: 'STUCK',
  attempts: 8,
  nextAttemptAt: '2026-12-24T02:00:00Z',
  lastError: 'The partner did not answer',
  finishedAt: '2026-12-24T01:30:00Z',
};

describe('the events page', () => {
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
  const request = (path: string) =>
    vi.waitFor(() => http.expectOne(`${API}${path}`), { timeout: 5000 });

  function button(label: string) {
    return vi.waitFor(() => {
      const found = Array.from(document.querySelectorAll('button')).find(
        (b) => (b.ariaLabel ?? b.textContent.trim()) === label && !b.disabled,
      );
      expect(found, `button ${label}`).toBeDefined();
      return found!;
    });
  }

  async function open(permissions = USER.permissions) {
    TestBed.inject(TokenStore).set('token-1', new Date(Date.now() + 60_000).toISOString());
    const start = harness.navigateByUrl('/admin/events');
    (await request('/auth/me')).flush({ ...USER, permissions });
    (await request('/platform/navigation')).flush([]);
    await start;
  }

  it('lists stuck events and sends one again', async () => {
    await open();
    (await request(`${DELIVERIES}?status=STUCK`)).flush([STUCK]);
    await vi.waitFor(() => expect(text()).toContain('The partner did not answer'));
    expect(text()).toContain('medusa-hooks:send');

    (await button('Try again procurement.goods-receipt.posted for medusa-hooks:send')).click();
    (await request(`${DELIVERIES}/d1/retry`)).flush(null);
    (await request(`${DELIVERIES}?status=STUCK`)).flush([]);
    await vi.waitFor(() => expect(text()).toContain('No event is stuck.'));
    expect(text()).toContain('again for medusa-hooks:send.');

    Array.from(document.querySelectorAll<HTMLButtonElement>('mat-button-toggle button'))
      .find((b) => b.textContent.trim() === 'Waiting')!
      .click();
    (await request(`${DELIVERIES}?status=PENDING`)).flush([
      { ...STUCK, status: 'PENDING', attempts: 2 },
    ]);
    await vi.waitFor(() => expect(text()).toContain('Next try'));
    expect(text()).not.toContain('Try again');
  });

  it('offers no retry without the permission', async () => {
    await open(['platform.event.read']);
    (await request(`${DELIVERIES}?status=STUCK`)).flush([STUCK]);
    await vi.waitFor(() => expect(text()).toContain('The partner did not answer'));
    expect(text()).not.toContain('Try again');
  });
});
