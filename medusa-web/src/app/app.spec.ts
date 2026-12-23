import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ApplicationRef, Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { createAppConfig } from './app.config';
import { loginUrl, safeReturnUrl } from './core/auth/auth.guard';
import { AuthService } from './core/auth/auth.service';
import { TokenStore } from './core/auth/token-store';
import { FrontendModuleManifest, requireUniqueRoutes } from './core/modules/frontend-module';

const API = 'https://api.example/api/v1';
const USER = {
  id: '1',
  username: 'sam',
  email: 'sam@example.com',
  organization: { id: '2', code: 'acme', name: 'Acme Ltd' },
  roles: ['reader'],
  permissions: ['platform.module.read', 'platform.module.activate', 'platform.module.deactivate'],
};

@Component({ template: 'The list of orders' })
class Orders {}

const MODULES: readonly FrontendModuleManifest[] = [
  {
    moduleId: 'test-orders',
    routes: [
      {
        routeKey: 'orders.list',
        path: 'orders',
        title: 'Orders',
        loadChildren: () => [{ path: '', component: Orders }],
      },
    ],
  },
];
const ORDERS_ENTRY = {
  moduleId: 'test-orders',
  moduleName: 'Orders',
  routeKey: 'orders.list',
  label: 'All orders',
};

/** Runs the real routes, pages, guard and interceptor against a fake backend. */
describe('the application', () => {
  let http: HttpTestingController;
  let harness: RouterTestingHarness;

  beforeEach(async () => {
    sessionStorage.clear();
    TestBed.configureTestingModule({
      providers: [
        ...createAppConfig({ apiBaseUrl: 'https://api.example', instanceName: 'Acme' }, MODULES)
          .providers,
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    harness = await RouterTestingHarness.create();
  });

  afterEach(() => http.verify());

  const url = () => TestBed.inject(Router).url;
  const text = () => document.body.textContent;
  const page = () => harness.fixture.nativeElement as HTMLElement;

  function storeToken(lifetimeMs = 60_000) {
    TestBed.inject(TokenStore).set('token-1', new Date(Date.now() + lifetimeMs).toISOString());
  }

  async function request(path: string) {
    // The first visit to a page loads its code, which takes a while on a slow machine.
    return vi.waitFor(() => http.expectOne(`${API}${path}`), 5000);
  }

  async function submit(username: string, password: string) {
    const [name, secret] = Array.from(page().querySelectorAll('input'));
    for (const [input, value] of [
      [name, username],
      [secret, password],
    ] as const) {
      input.value = value;
      input.dispatchEvent(new Event('input'));
    }
    page().querySelector<HTMLButtonElement>('button[type=submit]')!.click();
    await harness.fixture.whenStable();
  }

  async function openDashboard(entries: unknown[] = []) {
    storeToken();
    const navigation = harness.navigateByUrl('/');
    (await request('/auth/me')).flush(USER);
    (await request('/platform/navigation')).flush(entries);
    await navigation;
    (await request('/platform/modules')).flush([module('ACTIVE')]);
    await harness.fixture.whenStable();
  }

  function menu() {
    return Array.from(page().querySelectorAll('mat-sidenav nav a')).map((a) =>
      a.textContent.trim(),
    );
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

  function module(activationStatus: string, registrationStatus = 'REGISTERED') {
    return {
      id: 'test-orders',
      name: 'Orders',
      description: 'Keeps orders',
      version: '1.0.0',
      registrationStatus,
      activationStatus,
      dependencies: ['test-catalog'],
      neededBy: [] as string[],
    };
  }

  async function openModules(modules: unknown[], entries: unknown[] = []) {
    await openDashboard(entries);
    await harness.navigateByUrl('/admin/modules');
    (await request('/platform/modules')).flush(modules);
    await vi.waitFor(() => expect(text()).not.toContain('Loading…'));
  }

  it('sends visitors to the login page and remembers where they were going', async () => {
    await harness.navigateByUrl('/');
    expect(url()).toBe('/login');

    expect(text()).toContain('Acme');
    expect(loginUrl(TestBed.inject(Router), '/modules').toString()).toBe(
      '/login?returnUrl=%2Fmodules',
    );
  });

  it('logs in without a token, then loads the user with it', async () => {
    await harness.navigateByUrl('/login');
    await submit('sam', 'secret-password');

    const login = await request('/auth/login');
    expect(login.request.body).toEqual({ username: 'sam', password: 'secret-password' });
    expect(login.request.headers.has('Authorization')).toBe(false);
    login.flush({
      accessToken: 'token-1',
      tokenType: 'Bearer',
      expiresAt: new Date(Date.now() + 60_000).toISOString(),
    });
    const me = await request('/auth/me');
    expect(me.request.headers.get('Authorization')).toBe('Bearer token-1');
    me.flush(USER);
    (await request('/platform/navigation')).flush([]);

    await vi.waitFor(() => expect(url()).toBe('/'));
    await vi.waitFor(() => expect(text()).toContain('Welcome back, sam'));
    (await request('/platform/modules')).flush([module('INACTIVE')]);
    await vi.waitFor(() => expect(text()).toContain('0/1'));
    expect(text()).toContain('Acme Ltd');
    expect(TestBed.inject(AuthService).hasPermission('platform.module.read')).toBe(true);
    expect(TestBed.inject(AuthService).hasPermission('platform.user.read')).toBe(false);
  });

  it('shows why a login failed and stays on the page', async () => {
    await harness.navigateByUrl('/login');
    await submit('sam', 'wrong');
    (await request('/auth/login')).flush(
      { code: 'INVALID_CREDENTIALS', detail: 'The username or password is incorrect.' },
      { status: 401, statusText: 'Unauthorized' },
    );

    await vi.waitFor(() => expect(text()).toContain('The username or password is incorrect.'));
    expect(url()).toBe('/login');
    expect(TestBed.inject(TokenStore).get()).toBeUndefined();
  });

  it('does not call the backend when a field is empty', async () => {
    await harness.navigateByUrl('/login');
    await submit('sam', '');

    http.expectNone(`${API}/auth/login`);
    expect(text()).toContain('Enter your password.');
  });

  it('keeps the user logged in after a reload', async () => {
    await openDashboard();

    expect(text()).toContain('Welcome back, sam');
  });

  it('skips the login page for a user who is logged in', async () => {
    storeToken();
    const navigation = harness.navigateByUrl('/login?returnUrl=%2Fno-access');
    (await request('/auth/me')).flush(USER);
    (await request('/platform/navigation')).flush([]);
    await navigation;

    expect(url()).toBe('/no-access');
  });

  it('asks for a login when the stored token has expired', async () => {
    storeToken(-1);
    await harness.navigateByUrl('/');

    expect(url()).toBe('/login');
  });

  it('asks for a login when the backend rejects the stored token', async () => {
    storeToken();
    const navigation = harness.navigateByUrl('/');
    (await request('/auth/me')).flush({}, { status: 401, statusText: 'Unauthorized' });
    await navigation.catch(() => undefined);

    await vi.waitFor(() => expect(url()).toBe('/login'));
    expect(TestBed.inject(TokenStore).get()).toBeUndefined();
  });

  it('keeps the token when the backend cannot be reached', async () => {
    storeToken();
    const navigation = harness.navigateByUrl('/');
    (await request('/auth/me')).error(new ProgressEvent('error'));
    await navigation.catch(() => undefined);

    await vi.waitFor(() => expect(url()).toContain('/unavailable'));
    expect(TestBed.inject(TokenStore).get()).toBe('token-1');
  });

  it('logs out from the user menu', async () => {
    await openDashboard();
    page().querySelector<HTMLButtonElement>('.account')!.click();
    await harness.fixture.whenStable();
    expect(text()).toContain('sam@example.com');
    Array.from(document.querySelectorAll<HTMLElement>('[mat-menu-item]'))
      .find((item) => item.textContent.trim() === 'Log out')!
      .click();

    await vi.waitFor(() => expect(url()).toBe('/login'));
    expect(TestBed.inject(TokenStore).get()).toBeUndefined();
  });

  it.each([
    ['/modules', '/modules'],
    ['//evil.example', '/'],
    ['/\\evil.example', '/'],
    ['https://evil.example', '/'],
    [null, '/'],
  ])('returns from %s to %s after login', (value, expected) => {
    expect(safeReturnUrl(value)).toBe(expected);
  });

  it('shows the menu entries that the backend returns and the build knows', async () => {
    await openDashboard([
      ORDERS_ENTRY,
      { moduleId: 'test-orders', routeKey: 'https://evil.example', label: 'Unknown key' },
      { moduleId: 'other-module', routeKey: 'orders.list', label: 'Key of another module' },
    ]);

    expect(menu()).toEqual(['Dashboard', 'All orders', 'Modules']);
    expect(page().querySelector('.apps a')?.getAttribute('href')).toBe('/apps/orders');
    await vi.waitFor(() => expect(text()).toContain('1/1'));
    const headings = page().querySelectorAll('mat-sidenav nav h2');
    expect(Array.from(headings).map((h) => h.textContent.trim())).toEqual([
      'Orders',
      'Administration',
    ]);
  });

  it('filters the menu by entry and group name', async () => {
    await openDashboard([ORDERS_ENTRY]);
    const filter = page().querySelector<HTMLInputElement>('[aria-label="Filter menu"]')!;
    const type = async (value: string) => {
      filter.value = value;
      filter.dispatchEvent(new Event('input'));
      await harness.fixture.whenStable();
    };

    await type('ALL');
    expect(menu()).toEqual(['All orders']);
    await type('admin');
    expect(menu()).toEqual(['Modules']);
    await type('nothing like this');
    expect(menu()).toEqual([]);
    expect(text()).toContain('Nothing matches');
    filter.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
    await harness.fixture.whenStable();
    expect(menu()).toEqual(['Dashboard', 'All orders', 'Modules']);
  });

  it('opens a module page while its module is on', async () => {
    await openDashboard([ORDERS_ENTRY]);
    const navigation = harness.navigateByUrl('/apps/orders');
    (await request('/platform/navigation')).flush([ORDERS_ENTRY]);
    await navigation;

    expect(url()).toBe('/apps/orders');
    expect(text()).toContain('The list of orders');
  });

  it('blocks a typed address once the module is off, and removes its menu entry', async () => {
    await openDashboard([ORDERS_ENTRY]);
    const navigation = harness.navigateByUrl('/apps/orders');
    (await request('/platform/navigation')).flush([]);
    await navigation;
    await harness.fixture.whenStable();

    expect(url()).toBe('/no-access');
    expect(text()).not.toContain('The list of orders');
    expect(menu()).toEqual(['Dashboard', 'Modules']);
  });

  it('keeps users without permission off the module management page', async () => {
    storeToken();
    const navigation = harness.navigateByUrl('/admin/modules');
    (await request('/auth/me')).flush({ ...USER, permissions: [] });
    await navigation;
    (await request('/platform/navigation')).flush([]);

    expect(url()).toBe('/no-access');
    expect(menu()).toEqual(['Dashboard']);
  });

  it('turns a module on and updates the menu', async () => {
    await openModules([module('INACTIVE')]);
    expect(text()).toContain('test-catalog');
    (await button('Turn on Orders')).click();
    (await request('/platform/modules/test-orders/activate')).flush(module('ACTIVE'));
    (await request('/platform/modules')).flush([module('ACTIVE')]);
    (await request('/platform/navigation')).flush([ORDERS_ENTRY]);

    await button('Turn off Orders');
    await vi.waitFor(() => expect(menu()).toContain('All orders'));
  });

  it('asks before turning a module off', async () => {
    await openModules([module('ACTIVE')], [ORDERS_ENTRY]);
    (await button('Turn off Orders')).click();
    (await button('Turn off')).click();
    (await request('/platform/modules/test-orders/deactivate')).flush(module('INACTIVE'));
    (await request('/platform/modules')).flush([module('INACTIVE')]);
    (await request('/platform/navigation')).flush([]);

    await button('Turn on Orders');
    await vi.waitFor(() => expect(menu()).not.toContain('All orders'));
  });

  it('shows why a module could not be turned on', async () => {
    await openModules([module('INACTIVE')]);
    (await button('Turn on Orders')).click();
    (await request('/platform/modules/test-orders/activate')).flush(
      { code: 'MODULE_DEPENDENCIES_INACTIVE', detail: 'This module needs test-catalog.' },
      { status: 409, statusText: 'Conflict' },
    );

    await vi.waitFor(() => expect(text()).toContain('This module needs test-catalog.'));
  });

  it('keeps a needed module on, and shows what it needs and what needs it', async () => {
    const catalog = {
      ...module('ACTIVE'),
      id: 'test-catalog',
      name: 'Catalog',
      dependencies: [],
      neededBy: ['test-orders'],
    };
    await openModules([catalog, module('ACTIVE')]);
    expect(text()).toContain('Needed by');
    const turnOff = document.querySelector<HTMLButtonElement>(
      'button[aria-label="Turn off Catalog"]',
    )!;
    expect(turnOff.disabled).toBe(true);
    expect(turnOff.title).toBe('Needed by Orders');

    Array.from(page().querySelectorAll<HTMLAnchorElement>('a'))
      .find((a) => a.textContent.trim() === 'Orders')!
      .click();
    (await request('/platform/modules/test-orders')).flush({
      module: { ...module('ACTIVE') },
      contractVersion: '1.6',
      needs: [
        {
          moduleId: 'test-catalog',
          name: 'Catalog',
          minimumVersion: '1.2.0',
          version: '1.1.0',
          installed: true,
          active: true,
          fits: false,
        },
      ],
      neededBy: [],
      permissions: [{ key: 'orders.read', description: 'See orders' }],
    });
    await vi.waitFor(() => expect(text()).toContain('Built for platform contract'));
    expect(url()).toBe('/admin/modules/test-orders');
    expect(text()).toContain('1.2.0 or a later 1.x');
    expect(text()).toContain('Version 1.1.0 does not fit');
    expect(text()).toContain('No other module.');
    expect(text()).toContain('See orders');
    expect(text()).toContain('Possible. Its data is kept.');
  });

  it('does not offer to turn on a module that is no longer installed', async () => {
    await openModules([module('INACTIVE', 'MISSING')]);

    expect(text()).toContain('Not installed');
    expect(text()).not.toContain('Turn on');
  });

  it('rejects two modules that use the same route', () => {
    expect(() => requireUniqueRoutes([...MODULES, ...MODULES])).toThrow('already taken');
  });

  describe('user management', () => {
    const PERMISSIONS = [
      'platform.user.read',
      'platform.user.create',
      'platform.user.activate',
      'platform.user.deactivate',
      'platform.user.assign-roles',
      'platform.role.read',
    ];
    const ROLES = [
      { id: 'r1', code: 'reader', name: 'Reader', description: 'Reads' },
      { id: 'r2', code: 'writer', name: 'Writer', description: 'Writes' },
    ];
    const sam = {
      id: '1',
      username: 'sam',
      email: 'sam@example.com',
      active: true,
      roles: ['reader'],
      createdAt: '2026-01-02T03:04:05Z',
      updatedAt: '2026-01-02T03:04:05Z',
    };
    const kim = {
      id: '9',
      username: 'kim',
      email: 'kim@example.com',
      active: true,
      roles: ['reader'],
      createdAt: '2026-01-02T03:04:05Z',
      updatedAt: '2026-01-02T03:04:05Z',
    };

    const list = (query = 'page=0&size=20&sort=username&direction=asc') =>
      request(`/platform/users?${query}`);
    const result = (items: unknown[], totalItems = items.length, page = 0) => ({
      items,
      page,
      size: 20,
      totalItems,
    });

    async function login(path: string, permissions: string[]) {
      storeToken();
      const navigation = harness.navigateByUrl(path);
      (await request('/auth/me')).flush({ ...USER, permissions });
      await navigation;
      (await request('/platform/navigation')).flush([]);
    }

    async function openUsers(users = [kim, sam], permissions = PERMISSIONS, total = users.length) {
      await login('/admin/users', permissions);
      (await list()).flush(result(users, total));
      await vi.waitFor(() => expect(text()).toContain('sam@example.com'));
    }

    async function openUser(user: typeof sam, permissions = PERMISSIONS) {
      await login(`/admin/users/${user.id}`, permissions);
      (await request(`/platform/users/${user.id}`)).flush(user);
      await vi.waitFor(() => expect(text()).toContain(user.email));
    }

    function dialogButton(label: string) {
      return vi.waitFor(() => {
        const found = Array.from(
          document.querySelectorAll<HTMLButtonElement>('mat-dialog-container button'),
        ).find((b) => b.textContent.trim() === label);
        expect(found, `dialog button ${label}`).toBeDefined();
        return found!;
      });
    }

    function search(value: string) {
      const input = page().querySelector<HTMLInputElement>('[aria-label="Search users"]')!;
      input.value = value;
      input.dispatchEvent(new Event('input'));
      input.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }));
    }

    function fill(values: string[]) {
      const inputs = document.querySelectorAll<HTMLInputElement>('app-new-user input');
      values.forEach((value, index) => {
        inputs[index].value = value;
        inputs[index].dispatchEvent(new Event('input'));
      });
    }

    it('opens a user from the list', async () => {
      await openUsers();
      expect(text()).toContain('2 users');
      page().querySelector<HTMLElement>('tr.open-row')!.click();
      (await request('/platform/users/9')).flush(kim);

      await vi.waitFor(() => expect(url()).toBe('/admin/users/9'));
      await vi.waitFor(() => expect(text()).toContain('kim@example.com'));
      expect(page().querySelector('.crumbs a')?.getAttribute('href')).toBe('/admin/users');
    });

    it('searches and sorts the list through the address', async () => {
      await openUsers();
      search('KI');
      (await list('page=0&size=20&sort=username&direction=asc&search=KI')).flush(result([kim]));
      await vi.waitFor(() => expect(text()).toContain('1 user'));
      expect(url()).toBe('/admin/users?search=KI');

      page().querySelector<HTMLElement>('th.mat-column-email')!.click();
      (await list('page=0&size=20&sort=email&direction=asc&search=KI')).flush(result([kim]));
      await vi.waitFor(() => expect(url()).toContain('sort=email'));

      search('');
      (await list('page=0&size=20&sort=email&direction=asc')).flush(result([]));
      await vi.waitFor(() => expect(text()).toContain('There are no users.'));
    });

    it('loads further pages', async () => {
      await openUsers([kim, sam], PERMISSIONS, 21);
      (await button('Next page')).click();
      (await list('page=1&size=20&sort=username&direction=asc')).flush(
        result([{ ...kim, username: 'zoe' }], 21, 1),
      );

      await vi.waitFor(() => expect(text()).toContain('zoe'));
      expect(url()).toBe('/admin/users?page=1&size=20');
    });

    it('creates a user, explains a conflict, and then offers roles', async () => {
      await openUsers();
      Array.from(page().querySelectorAll('a'))
        .find((a) => a.textContent.trim() === 'New user')!
        .click();
      const submit = await button('Create user');
      await TestBed.inject(ApplicationRef).whenStable();
      fill(['x', 'not-an-email', 'short']);
      submit.click();
      await vi.waitFor(() => expect(text()).toContain('Enter a valid email address.'));
      expect(text()).toContain('Use 12 to 72 characters.');
      http.expectNone(`${API}/platform/users`);

      fill(['lee', 'lee@example.com', 'a long password']);
      submit.click();
      (await request('/platform/users')).flush(
        { code: 'USERNAME_TAKEN', detail: 'This username is already in use.' },
        { status: 409, statusText: 'Conflict' },
      );
      await vi.waitFor(() => expect(text()).toContain('This username is already in use.'));

      (await button('Create user')).click();
      const creation = await request('/platform/users');
      expect(creation.request.body).toEqual({
        username: 'lee',
        email: 'lee@example.com',
        password: 'a long password',
      });
      const lee = { ...kim, id: '7', username: 'lee', email: 'lee@example.com', roles: [] };
      creation.flush(lee);
      (await request('/platform/users/7')).flush(lee);
      (await request('/platform/roles')).flush(ROLES);

      await vi.waitFor(() => expect(text()).toContain('Roles of lee'));
      expect(url()).toBe('/admin/users/7');
    });

    it('resets a password with a temporary one, and unlocks', async () => {
      await openUser({ ...kim, lockedUntil: '2026-01-02T05:00:00Z' } as typeof kim, [
        ...PERMISSIONS,
        'platform.user.reset-password',
      ]);
      expect(text()).toContain('after too many wrong passwords');
      (await button('Unlock')).click();
      (await request('/platform/users/9/unlock')).flush(kim);
      await vi.waitFor(() => expect(text()).not.toContain('Unlock'));

      (await button('Reset password')).click();
      const field = await vi.waitFor(() => {
        const found = document.querySelector<HTMLInputElement>('app-reset-password-dialog input');
        expect(found).not.toBeNull();
        return found!;
      });
      field.value = 'short';
      field.dispatchEvent(new Event('input'));
      (await dialogButton('Reset password')).click();
      await vi.waitFor(() => expect(text()).toContain('Use 12 to 72 characters.'));
      http.expectNone(`${API}/platform/users/9/password`);

      field.value = 'a temporary password';
      field.dispatchEvent(new Event('input'));
      (await dialogButton('Reset password')).click();
      const reset = await request('/platform/users/9/password');
      expect(reset.request.body).toEqual({ temporaryPassword: 'a temporary password' });
      reset.flush({ ...kim, passwordChangeRequired: true });
      await vi.waitFor(() => expect(text()).toContain('They choose their own at the next login.'));
    });

    it('never offers to reset your own password', async () => {
      await openUser(sam, [...PERMISSIONS, 'platform.user.reset-password']);
      expect(text()).not.toContain('Reset password');
    });

    it('replaces the roles of a user', async () => {
      await openUser(kim);
      (await button('Change roles')).click();
      (await request('/platform/roles')).flush(ROLES);
      const boxes = await vi.waitFor(() => {
        const found = document.querySelectorAll<HTMLInputElement>('input[type=checkbox]');
        expect(Array.from(found).map((box) => box.checked)).toEqual([true, false]);
        return found;
      });
      boxes[0].click();
      boxes[1].click();
      (await button('Save roles')).click();

      const change = await request('/platform/users/9/roles');
      expect(change.request.body).toEqual({ roleIds: ['r2'] });
      change.flush({ ...kim, roles: ['writer'] });
      await vi.waitFor(() => expect(text()).toContain('writer'));
    });

    it('never offers to change your own roles', async () => {
      await openUser(sam);

      expect(text()).toContain('(you)');
      expect(text()).not.toContain('Change roles');
    });

    it('never offers to deactivate yourself', async () => {
      await openUser(sam);

      expect(text()).toContain('(you)');
      expect(text()).not.toContain('Deactivate');
    });

    it('asks before deactivating, and can activate again', async () => {
      await openUser(kim);
      (await button('Deactivate')).click();
      (await dialogButton('Deactivate')).click();
      (await request('/platform/users/9/deactivate')).flush({ ...kim, active: false });
      await vi.waitFor(() => expect(text()).toContain('This user cannot log in.'));

      (await button('Activate')).click();
      (await request('/platform/users/9/activate')).flush(kim);
      await button('Deactivate');
    });

    it('offers no changes to a user who may only read', async () => {
      await openUsers([kim, sam], ['platform.user.read']);
      expect(menu()).toEqual(['Dashboard', 'Users']);
      expect(text()).not.toContain('New user');

      await harness.navigateByUrl('/admin/users/9');
      (await request('/platform/users/9')).flush(kim);
      await vi.waitFor(() => expect(text()).toContain('Last changed'));
      expect(page().querySelectorAll('app-page-header button')).toHaveLength(0);
    });
  });

  describe('module settings', () => {
    const PATH = '/platform/configurations/test-orders';
    const base = {
      required: false,
      minimum: null,
      maximum: null,
      maxLength: null,
      allowedValues: [],
      platformValue: null,
      organizationValue: null,
    };
    const pageSize = {
      ...base,
      key: 'orders.pageSize',
      description: 'Orders per page',
      type: 'INTEGER',
      required: true,
      allowedScopes: ['PLATFORM', 'ORGANIZATION'],
      minimum: 1,
      maximum: 100,
      defaultValue: '20',
      effectiveValue: '20',
    };
    const warehouse = {
      ...base,
      key: 'orders.warehouse',
      description: 'Main warehouse',
      type: 'STRING',
      required: true,
      allowedScopes: ['PLATFORM'],
      defaultValue: null,
      effectiveValue: null,
    };
    const settings = (...list: unknown[]) => ({
      moduleId: 'test-orders',
      moduleName: 'Orders',
      settings: list,
    });

    async function openSettings(
      permissions = ['platform.configuration.read', 'platform.configuration.update'],
    ) {
      storeToken();
      const navigation = harness.navigateByUrl('/admin/modules/test-orders/settings');
      (await request('/auth/me')).flush({ ...USER, permissions });
      await navigation;
      (await request('/platform/navigation')).flush([]);
      (await request(PATH)).flush(settings(pageSize, warehouse));
      await vi.waitFor(() => expect(text()).toContain('Settings of Orders'));
      await TestBed.inject(ApplicationRef).whenStable();
    }

    function enter(index: number, value: string) {
      const input = page().querySelectorAll<HTMLInputElement>('app-settings input')[index];
      input.value = value;
      input.dispatchEvent(new Event('input'));
      input.dispatchEvent(new Event('blur'));
    }

    it('saves only what changed and shows the stored result', async () => {
      await openSettings();
      expect(text()).toContain('Not set, so 20 is used');
      enter(0, '30');
      (await button('Save')).click();

      const change = await request(PATH);
      expect(change.request.method).toBe('PUT');
      expect(change.request.body).toEqual({
        scope: 'PLATFORM',
        values: { 'orders.pageSize': '30' },
      });
      change.flush(settings({ ...pageSize, platformValue: '30' }, warehouse));
      await vi.waitFor(() => expect(text()).toContain('Saved.'));

      enter(0, '');
      (await button('Save')).click();
      const removal = await request(PATH);
      expect(removal.request.body.values).toEqual({ 'orders.pageSize': null });
      removal.flush(settings(pageSize, warehouse));
    });

    it('does not send values that break the rules', async () => {
      await openSettings();
      enter(0, '101');
      (await button('Save')).click();

      await vi.waitFor(() => expect(text()).toContain('Enter a whole number from 1 to 100.'));
      http.expectNone(`${API}${PATH}`);
    });

    it('keeps the entered value when the backend rejects it', async () => {
      await openSettings();
      enter(1, 'Berlin');
      (await button('Save')).click();
      (await request(PATH)).flush(
        { code: 'INVALID_CONFIGURATION', detail: 'orders.warehouse is not acceptable.' },
        { status: 400, statusText: 'Bad Request' },
      );

      await vi.waitFor(() => expect(text()).toContain('orders.warehouse is not acceptable.'));
      expect(page().querySelectorAll<HTMLInputElement>('app-settings input')[1].value).toBe(
        'Berlin',
      );
    });

    it('offers an organization only the settings it may have', async () => {
      await openSettings();
      (await button('Only Acme Ltd')).click();
      await vi.waitFor(() => expect(text()).not.toContain('Main warehouse'));
      await TestBed.inject(ApplicationRef).whenStable();
      enter(0, '40');
      (await button('Save')).click();

      const change = await request(PATH);
      expect(change.request.body.scope).toBe('ORGANIZATION');
      change.flush(settings({ ...pageSize, organizationValue: '40' }, warehouse));
    });

    it('is read-only without the permission to change settings', async () => {
      await openSettings(['platform.configuration.read']);

      expect(page().querySelector<HTMLInputElement>('app-settings input')?.disabled).toBe(true);
      expect(text()).not.toContain('Discard changes');
    });
  });
});
