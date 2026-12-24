import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { RouterTestingHarness } from '@angular/router/testing';
import { createAppConfig } from '../../app.config';
import { TokenStore } from '../../core/auth/token-store';

const API = 'https://api.example/api/v1';
const HEALTH = '/platform/system/health';
const USER = {
  id: '1',
  username: 'sam',
  email: 'sam@example.com',
  organization: { id: '2', code: 'acme', name: 'Acme Ltd' },
  roles: ['admin'],
  permissions: ['platform.system.read'],
  passwordChangeRequired: false,
};
const REPORT = {
  status: 'AMBER',
  checkedAt: '2026-12-24T07:00:00Z',
  cards: [
    {
      key: 'database',
      name: 'Database',
      status: 'GREEN',
      summary: 'Answering in 3 ms',
      detail: 'PostgreSQL 18.7',
      link: null,
    },
    {
      key: 'events',
      name: 'Events',
      status: 'AMBER',
      summary: '2 stuck deliveries',
      detail: 'A receiver gave up on these.',
      link: '/admin/events',
    },
  ],
};

describe('the system health page', () => {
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

  it('shows each part with its mark, and checks again', async () => {
    TestBed.inject(TokenStore).set('token-1', new Date(Date.now() + 60_000).toISOString());
    const start = harness.navigateByUrl('/admin/system-health');
    (await request('/auth/me')).flush(USER);
    (await request('/platform/navigation')).flush([]);
    await start;
    (await request(HEALTH)).flush(REPORT);
    await vi.waitFor(() => expect(text()).toContain('2 stuck deliveries'));
    expect(text()).toContain('Needs a look');
    expect(text()).toContain('PostgreSQL 18.7');
    expect(document.querySelector('.card.amber a')?.getAttribute('href')).toBe('/admin/events');
    expect(document.querySelectorAll('.card.green')).toHaveLength(1);

    Array.from(document.querySelectorAll('button'))
      .find((b) => b.textContent.trim() === 'Check again')!
      .click();
    (await request(HEALTH)).flush({ ...REPORT, status: 'GREEN', cards: [REPORT.cards[0]] });
    await vi.waitFor(() => expect(text()).not.toContain('stuck'));
    expect(document.querySelector('.overall')?.textContent).toContain('All good');
  });
});
