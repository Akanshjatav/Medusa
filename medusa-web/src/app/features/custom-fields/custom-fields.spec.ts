import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ApplicationRef } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { createAppConfig } from '../../app.config';
import { TokenStore } from '../../core/auth/token-store';

const API = 'https://api.example/api/v1';
const FIELDS = '/platform/custom-fields';
const ENTITY = {
  key: 'inventory.product',
  label: 'Product',
  moduleId: 'medusa-inventory',
  systemFields: ['code'],
};
const READ = 'platform.metadata.read';
const MANAGE = 'platform.metadata.manage';

function definition(changes: Record<string, unknown> = {}) {
  return {
    key: 'material',
    label: 'Material',
    description: null,
    type: 'TEXT',
    required: false,
    position: 0,
    listColumn: false,
    maxLength: 30,
    minimum: null,
    maximum: null,
    decimalPlaces: null,
    options: [],
    ...changes,
  };
}

function version(number: number, status: string, changes: Record<string, unknown> = {}) {
  return {
    version: number,
    status,
    definition: definition(changes),
    createdAt: '2026-12-22T10:00:00Z',
    createdBy: '1',
    publishedAt: status === 'DRAFT' ? null : '2026-12-22T10:00:00Z',
    publishedBy: status === 'DRAFT' ? null : '1',
  };
}

function field(versions: ReturnType<typeof version>[]) {
  const published = versions.find((v) => v.status === 'PUBLISHED') ?? null;
  const draft = versions.find((v) => v.status === 'DRAFT') ?? null;
  return {
    id: 'f1',
    entity: 'inventory.product',
    moduleId: 'medusa-inventory',
    key: 'material',
    status: published ? 'PUBLISHED' : versions.length > (draft ? 1 : 0) ? 'RETIRED' : 'DRAFT',
    published,
    draft,
    versions,
    createdAt: '2026-12-22T10:00:00Z',
  };
}

describe('the custom field pages', () => {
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
  const navigation = async () => (await request('/platform/navigation')).flush([]);

  async function open(permissions: string[], fields: unknown[]) {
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
    await vi.waitFor(() => expect(link('Custom fields')).toBeDefined());
    link('Custom fields')!.click();
    (await request(`${FIELDS}/entities`)).flush([ENTITY]);
    (await request(`${FIELDS}?entity=inventory.product`)).flush(fields);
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

  function input(name: string) {
    return document.querySelector<HTMLInputElement>(
      `app-custom-field [formcontrolname="${name}"]`,
    )!;
  }

  function type(target: HTMLInputElement, value: string) {
    target.value = value;
    target.dispatchEvent(new Event('input'));
  }

  /** Agrees in the newest dialog: closed ones can linger in the test DOM. */
  async function confirm(action: string) {
    const found = await vi.waitFor(() => {
      const match = Array.from(
        document.querySelectorAll<HTMLButtonElement>('mat-dialog-actions button:last-child'),
      ).at(-1);
      expect(match?.textContent.trim()).toBe(action);
      return match!;
    });
    await stable();
    found.click();
  }

  async function choose(select: Element, option: string) {
    select.querySelector<HTMLElement>('.mat-mdc-select-trigger')!.click();
    await stable();
    const found = await vi.waitFor(() => {
      const match = Array.from(document.querySelectorAll<HTMLElement>('mat-option'))
        .reverse()
        .find((o) => o.textContent.trim() === option);
      expect(match, `option ${option}`).toBeDefined();
      return match!;
    });
    found.click();
    await stable();
  }

  it('creates a drop-down field as a draft and publishes it', async () => {
    await open([READ, MANAGE], []);
    expect(text()).toContain('There are no custom fields yet.');
    link('New field')!.click();
    (await request(`${FIELDS}/entities`)).flush([ENTITY]);
    const create = await button('Create draft');
    await stable();
    expect(text()).toContain('New product field');

    type(input('label'), 'Colour');
    type(input('key'), 'Colour');
    create.click();
    await vi.waitFor(() => expect(text()).toContain('Start with a lowercase letter'));
    http.expectNone(`${API}${FIELDS}`);

    type(input('key'), 'colour');
    await choose(
      document.querySelector('app-custom-field mat-select[formcontrolname="type"]')!,
      'Drop-down',
    );
    const rows = () =>
      document.querySelectorAll<HTMLInputElement>('[formarrayname="options"] input');
    type(rows()[0], 'red');
    type(rows()[1], 'Red');
    (await button('Add option')).click();
    await stable();
    type(rows()[2], 'blue');
    type(rows()[3], 'Blue');
    create.click();
    const creation = await request(FIELDS);
    expect(creation.request.body).toEqual({
      entity: 'inventory.product',
      key: 'colour',
      definition: {
        label: 'Colour',
        description: null,
        type: 'CHOICE',
        required: false,
        position: 0,
        listColumn: false,
        maxLength: null,
        minimum: null,
        maximum: null,
        decimalPlaces: null,
        options: [
          { value: 'red', label: 'Red' },
          { value: 'blue', label: 'Blue' },
        ],
      },
    });
    const draft = field([version(1, 'DRAFT', creation.request.body.definition)]);
    creation.flush(draft);
    (await request(`${FIELDS}/entities`)).flush([ENTITY]);
    (await request(`${FIELDS}/f1`)).flush(draft);
    await vi.waitFor(() => expect(url()).toBe('/admin/custom-fields/f1'));
    await vi.waitFor(() =>
      expect(text()).toContain('Products keep using nothing until you publish it.'),
    );

    (await button('Publish draft')).click();
    await confirm('Publish');
    const publishing = await request(`${FIELDS}/f1/publish`);
    publishing.flush(
      {
        code: 'CUSTOM_FIELD_INCOMPATIBLE',
        detail: '2 records have a value for Colour that this version does not allow.',
      },
      { status: 409, statusText: 'Conflict' },
    );
    await vi.waitFor(() => expect(text()).toContain('2 records have a value'));
    (await button('Publish draft')).click();
    await confirm('Publish');
    (await request(`${FIELDS}/f1/publish`)).flush(field([version(1, 'PUBLISHED')]));
    await vi.waitFor(() => expect(text()).toContain('Published v1'));
    await button('Retire');
  }, 30_000);

  it('restores an earlier version and retires the field', async () => {
    const twice = field([
      version(2, 'PUBLISHED', { label: 'Main material' }),
      version(1, 'SUPERSEDED'),
    ]);
    await open([READ, MANAGE], [twice]);
    expect(text()).toContain('Main material');
    expect(text()).toContain('Published v2');
    link('Main material')!.click();
    (await request(`${FIELDS}/entities`)).flush([ENTITY]);
    (await request(`${FIELDS}/f1`)).flush(twice);
    (await button('Restore')).click();
    await confirm('Restore');
    const restored = field([
      version(3, 'PUBLISHED'),
      version(2, 'SUPERSEDED', { label: 'Main material' }),
      version(1, 'SUPERSEDED'),
    ]);
    (await request(`${FIELDS}/f1/versions/1/restore`)).flush(restored);
    await vi.waitFor(() => expect(text()).toContain('Published v3'));

    (await button('Retire')).click();
    await confirm('Retire');
    (await request(`${FIELDS}/f1/retire`)).flush(
      field([version(3, 'SUPERSEDED'), version(2, 'SUPERSEDED'), version(1, 'SUPERSEDED')]),
    );
    await vi.waitFor(() => expect(text()).toContain('This field is retired.'));
  });

  it('shows a field read-only to someone who may only read', async () => {
    await open([READ], [field([version(1, 'PUBLISHED')])]);
    expect(link('New field')).toBeUndefined();
    link('Material')!.click();
    (await request(`${FIELDS}/entities`)).flush([ENTITY]);
    (await request(`${FIELDS}/f1`)).flush(field([version(1, 'PUBLISHED')]));
    await vi.waitFor(() => expect(text()).toContain('You may view this field but not change it.'));
    expect(input('label').disabled).toBe(true);
    expect(text()).not.toContain('Save draft');
    expect(text()).not.toContain('Retire');
  });
});
