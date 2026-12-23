import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ApplicationRef } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { createAppConfig } from '../../app.config';
import { TokenStore } from '../../core/auth/token-store';

const API = 'https://api.example/api/v1';
const ROLES = '/platform/roles';
const READ = 'platform.role.read';
const MANAGE = 'platform.role.manage';
const ADMIN = {
  id: 'r1',
  code: 'platform-administrator',
  name: 'Platform administrator',
  description: 'Everything',
  builtIn: true,
  permissionCount: 40,
  holderCount: 1,
  updatedAt: '2026-12-22T10:00:00Z',
};
const BUYER = {
  ...ADMIN,
  id: 'r2',
  code: 'buyer',
  name: 'Buyer',
  description: 'Buys things',
  builtIn: false,
  permissionCount: 1,
  holderCount: 2,
};
const GROUPS = [
  {
    moduleId: 'platform',
    name: 'Platform',
    active: true,
    permissions: [
      { key: READ, description: 'View roles', held: true },
      { key: MANAGE, description: 'Manage roles', held: true },
    ],
  },
  {
    moduleId: 'medusa-procurement',
    name: 'Procurement',
    active: false,
    permissions: [
      { key: 'procurement.order.read', description: 'View orders', held: true },
      { key: 'procurement.order.approve', description: 'Approve orders', held: false },
    ],
  },
];

function detail(changes: Record<string, unknown> = {}) {
  return {
    id: 'r2',
    code: 'buyer',
    name: 'Buyer',
    description: 'Buys things',
    builtIn: false,
    permissions: ['procurement.order.read'],
    holders: ['kim', 'lee'],
    updatedAt: '2026-12-22T10:00:00Z',
    ...changes,
  };
}

describe('the roles pages', () => {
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
  const request = (path: string, method = 'GET') =>
    vi.waitFor(() => http.expectOne({ url: `${API}${path}`, method }), { timeout: 5000 });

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
    await vi.waitFor(() => expect(link('Roles')).toBeDefined());
    link('Roles')!.click();
    (await request(ROLES)).flush([BUYER, ADMIN]);
    await vi.waitFor(() => expect(text()).toContain('2 roles'));
    await stable();
  }

  function link(label: string) {
    return Array.from(document.querySelectorAll('a')).find((a) => a.textContent.trim() === label);
  }

  function button(label: string) {
    return vi.waitFor(() => {
      const found = Array.from(document.querySelectorAll('button')).find(
        (b) => b.textContent.trim() === label && !b.disabled,
      );
      expect(found, `button ${label}`).toBeDefined();
      return found!;
    });
  }

  function input(name: string) {
    return document.querySelector<HTMLInputElement>(`app-role [formcontrolname="${name}"]`)!;
  }

  function type(target: HTMLInputElement, value: string) {
    target.value = value;
    target.dispatchEvent(new Event('input'));
  }

  function box(label: string) {
    const found = Array.from(document.querySelectorAll('mat-checkbox')).find((b) =>
      b.textContent.includes(label),
    );
    return found!.querySelector<HTMLInputElement>('input[type=checkbox]')!;
  }

  it('lists roles with their counts and kind, and searches them', async () => {
    await open([READ, MANAGE]);
    const rows = Array.from(document.querySelectorAll('tr.open-row')).map((row) =>
      Array.from(row.querySelectorAll('td')).map((cell) => cell.textContent.trim()),
    );
    expect(rows).toEqual([
      ['Buyer', 'buyer', '1', '2', 'Own'],
      ['Platform administrator', 'platform-administrator', '40', '1', 'Built in'],
    ]);
    expect(link('New role')).toBeDefined();

    await harness.navigateByUrl('/admin/roles?search=buy');
    await vi.waitFor(() => expect(text()).toContain('1 role'));
  });

  it('creates a role with only the permissions you hold', async () => {
    await open([READ, MANAGE]);
    link('New role')!.click();
    (await request(`${ROLES}/permissions`)).flush(GROUPS);
    const create = await button('Create role');
    await stable();
    expect(text()).toContain('Switched off');
    expect(box('Approve orders').disabled).toBe(true);
    expect(box('View orders').disabled).toBe(false);

    type(input('name'), 'Buyer');
    type(input('code'), 'Buyer!');
    create.click();
    await vi.waitFor(() => expect(text()).toContain('Use at most 50 lowercase letters'));
    http.expectNone(`${API}${ROLES}`);

    type(input('code'), 'buyer');
    box('View orders').click();
    await stable();
    expect(text()).toContain('1 of 2');
    create.click();
    const creation = await request(ROLES, 'POST');
    expect(creation.request.body).toEqual({
      code: 'buyer',
      name: 'Buyer',
      description: '',
      permissions: ['procurement.order.read'],
    });
    creation.flush(detail());
    await vi.waitFor(() => expect(url()).toBe('/admin/roles/r2'));
    (await request(`${ROLES}/permissions`)).flush(GROUPS);
    (await request(`${ROLES}/r2`)).flush(detail());
    await vi.waitFor(() => expect(text()).toContain('People with this role'));
    expect(text()).toContain('kim');
    expect(input('code').disabled).toBe(true);
  });

  it('saves changes, shows a refusal and deletes after asking', async () => {
    await open([READ, MANAGE]);
    link('Buyer')!.click();
    (await request(`${ROLES}/permissions`)).flush(GROUPS);
    (await request(`${ROLES}/r2`)).flush(detail());
    const save = await button('Save');
    await stable();
    expect(box('View orders').checked).toBe(true);

    type(input('name'), 'Purchaser');
    box('View roles').click();
    save.click();
    const change = await request(`${ROLES}/r2`, 'PUT');
    expect(change.request.body).toEqual({
      name: 'Purchaser',
      description: 'Buys things',
      permissions: ['platform.role.read', 'procurement.order.read'],
    });
    change.flush(detail({ name: 'Purchaser', permissions: [READ, 'procurement.order.read'] }));
    await vi.waitFor(() =>
      expect(document.querySelector('h1')?.textContent).toContain('Purchaser'),
    );

    (await button('Delete')).click();
    const agree = await vi.waitFor(() => {
      const match = Array.from(
        document.querySelectorAll<HTMLButtonElement>('mat-dialog-actions button:last-child'),
      ).at(-1);
      expect(match?.textContent.trim()).toBe('Delete');
      return match!;
    });
    await stable();
    agree.click();
    (await request(`${ROLES}/r2`, 'DELETE')).flush(
      { code: 'ROLE_IN_USE', detail: 'People still hold this role. Take it away from them first.' },
      { status: 409, statusText: 'Conflict' },
    );
    await vi.waitFor(() => expect(text()).toContain('People still hold this role.'));
    expect(url()).toBe('/admin/roles/r2');
  });

  it('shows built-in roles, and roles to readers, without changes', async () => {
    await open([READ]);
    expect(link('New role')).toBeUndefined();
    link('Buyer')!.click();
    (await request(`${ROLES}/permissions`)).flush(GROUPS);
    (await request(`${ROLES}/r2`)).flush(detail());
    await vi.waitFor(() => expect(text()).toContain('You may view this role but not change it.'));
    expect(input('name').disabled).toBe(true);
    expect(box('View orders').disabled).toBe(true);
    expect(text()).not.toContain('Delete');

    await harness.navigateByUrl('/admin/roles/r1');
    (await request(`${ROLES}/r1`)).flush(
      detail({ ...ADMIN, permissions: [READ, MANAGE], holders: ['admin'] }),
    );
    await vi.waitFor(() =>
      expect(text()).toContain('A built-in role is shared by every organization'),
    );
  });
});
