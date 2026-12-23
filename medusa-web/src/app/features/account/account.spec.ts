import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ApplicationRef } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { createAppConfig } from '../../app.config';
import { TokenStore } from '../../core/auth/token-store';

const API = 'https://api.example/api/v1';
const USER = {
  id: '1',
  username: 'sam',
  email: 'sam@example.com',
  organization: { id: '2', code: 'acme', name: 'Acme Ltd' },
  roles: ['reader'],
  permissions: ['platform.user.read'],
  passwordChangeRequired: false,
};
const TOKEN = { tokenType: 'Bearer', expiresAt: new Date(Date.now() + 60_000).toISOString() };

describe('the password pages', () => {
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

  function button(label: string) {
    return vi.waitFor(() => {
      const found = Array.from(document.querySelectorAll('button')).find(
        (b) => b.textContent.trim() === label && !b.disabled,
      );
      expect(found, `button ${label}`).toBeDefined();
      return found!;
    });
  }

  function fill(values: string[]) {
    const inputs = document.querySelectorAll<HTMLInputElement>('app-password-form input');
    values.forEach((value, index) => {
      inputs[index].value = value;
      inputs[index].dispatchEvent(new Event('input'));
    });
  }

  it('changes your password from the account menu and keeps you logged in', async () => {
    TestBed.inject(TokenStore).set('token-1', TOKEN.expiresAt);
    const start = harness.navigateByUrl('/account/password');
    (await request('/auth/me')).flush(USER);
    (await request('/platform/navigation')).flush([]);
    await start;
    const save = await button('Change password');
    await stable();

    fill(['old password', 'a brand new password', 'a different one!']);
    save.click();
    await vi.waitFor(() => expect(text()).toContain('The two new passwords differ.'));
    http.expectNone(`${API}/auth/password`);

    fill(['old password', 'a brand new password', 'a brand new password']);
    save.click();
    const wrong = await request('/auth/password');
    wrong.flush(
      { code: 'WRONG_PASSWORD', detail: 'The current password is incorrect.' },
      { status: 422, statusText: 'Unprocessable Content' },
    );
    await vi.waitFor(() => expect(text()).toContain('The current password is incorrect.'));

    (await button('Change password')).click();
    const change = await request('/auth/password');
    expect(change.request.body).toEqual({
      currentPassword: 'old password',
      newPassword: 'a brand new password',
    });
    change.flush({ ...TOKEN, accessToken: 'token-2', passwordChangeRequired: false });
    (await request('/auth/me')).flush(USER);
    await vi.waitFor(() => expect(text()).toContain('Your password has changed.'));
    expect(TestBed.inject(TokenStore).get()).toBe('token-2');
  });

  it('makes you choose a new password after a reset before anything else', async () => {
    TestBed.inject(TokenStore).set('token-1', TOKEN.expiresAt);
    const start = harness.navigateByUrl('/admin/users');
    (await request('/auth/me')).flush({ ...USER, permissions: [], passwordChangeRequired: true });
    await start;
    await vi.waitFor(() => expect(url()).toBe('/choose-password'));
    expect(text()).toContain('Choose a new password');
    expect(text()).toContain('Temporary password');
    const save = await button('Change password');
    await stable();

    fill(['a temporary password', 'a brand new password', 'a brand new password']);
    save.click();
    (await request('/auth/password')).flush({
      ...TOKEN,
      accessToken: 'token-2',
      passwordChangeRequired: false,
    });
    (await request('/auth/me')).flush({ ...USER, permissions: [] });
    await vi.waitFor(() => expect(url()).toBe('/'));
    (await request('/platform/navigation')).flush([]);
  });

  it('sends people without a temporary password away from the choosing page', async () => {
    TestBed.inject(TokenStore).set('token-1', TOKEN.expiresAt);
    const start = harness.navigateByUrl('/choose-password');
    (await request('/auth/me')).flush({ ...USER, permissions: [] });
    await start;
    (await request('/platform/navigation')).flush([]);
    await vi.waitFor(() => expect(url()).toBe('/'));
  });
});
