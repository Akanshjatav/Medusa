import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ApplicationRef } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { createAppConfig } from '../../app.config';
import { TokenStore } from '../../core/auth/token-store';

const API = 'https://api.example/api/v1';
const PRODUCTS = '/inventory/products';
const UNITS = '/inventory/units';
const CATEGORIES = '/inventory/categories';
const PUBLISHED = '/platform/custom-fields/published?entity=inventory.product';
const VIEWS = '/platform/saved-views';
const STAMP = {
  createdAt: '2026-12-20T10:00:00Z',
  updatedAt: '2026-12-20T10:00:00Z',
  createdBy: '1',
};
const PCS = { id: 'u1', code: 'PCS', name: 'Piece', decimalPlaces: 0, ...STAMP };
const BOX = { id: 'u2', code: 'BOX', name: 'Box', decimalPlaces: 2, ...STAMP };
const TOOLS = { id: 'c1', code: 'TOOLS', name: 'Tools', description: null, ...STAMP };
const MAIN = { id: 'w1', code: 'MAIN', name: 'Main warehouse', active: true };
const reference = ({ id, code, name, decimalPlaces }: typeof PCS) => ({
  id,
  code,
  name,
  decimalPlaces,
});
const HAMMER = {
  id: 'p1',
  code: 'HAM-01',
  name: 'Hammer',
  description: null,
  active: true,
  category: { id: 'c1', code: 'TOOLS', name: 'Tools' },
  baseUnit: reference(PCS),
  defaultWarehouse: MAIN,
  units: [{ unit: reference(BOX), factor: 12.0 }],
  customAttributes: {},
  ...STAMP,
};
const HAMMER_ITEM = {
  id: 'p1',
  code: 'HAM-01',
  name: 'Hammer',
  active: true,
  category: HAMMER.category,
  baseUnit: HAMMER.baseUnit,
  customAttributes: {},
};
const ENTRIES = [
  ['inventory.products', 'Products'],
  ['inventory.categories', 'Categories'],
  ['inventory.units', 'Units of measure'],
].map(([routeKey, label]) => ({
  moduleId: 'medusa-inventory',
  moduleName: 'Inventory',
  routeKey,
  label,
}));
const READ = 'inventory.catalog.read';
const MANAGE = 'inventory.catalog.manage';

/** Uses the registry that the real application uses, so this also checks the registration. */
describe('the inventory module', () => {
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
  const sorted = (size: number) => `?page=0&size=${size}&sort=code&direction=asc`;
  const navigation = async () => (await request('/platform/navigation')).flush(ENTRIES);

  /** The units and categories every product page loads for its choice lists. */
  async function options(units = [PCS, BOX], categories = [TOOLS]) {
    (await request(`${UNITS}${sorted(100)}`)).flush(page(units));
    (await request(`${CATEGORIES}${sorted(100)}`)).flush(page(categories));
  }

  /** The published custom fields of products, which product pages load. */
  async function published(fields: unknown[] = []) {
    (await request(PUBLISHED)).flush(fields);
  }

  /** The saved views of the product list, which it loads. */
  async function views(found: unknown[] = []) {
    (await request(`${VIEWS}?list=inventory.products`)).flush(found);
  }

  /** Goes to the dashboard first, as a user does, and then opens a page from the menu. */
  async function openMenu(label: string, permissions = [READ, MANAGE]) {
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
    await vi.waitFor(() => expect(link(label)).toBeDefined());
    link(label)!.click();
    await navigation();
  }

  async function openProducts(items: unknown[], permissions = [READ, MANAGE]) {
    await openMenu('Products', permissions);
    (await request(`${PRODUCTS}${sorted(20)}`)).flush(page(items));
    await options();
    await published();
    await views();
    await vi.waitFor(() => expect(text()).not.toContain('Loading…'));
    await stable();
  }

  async function openHammer(permissions = [READ, MANAGE]) {
    await openProducts([HAMMER_ITEM], permissions);
    link('HAM-01')!.click();
    await navigation();
    (await request(`${PRODUCTS}/p1`)).flush(HAMMER);
    await published();
    await vi.waitFor(() => expect(text()).toContain('1 BOX = 12 PCS'));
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

  function input(form: string, name: string) {
    return document.querySelector<HTMLInputElement | HTMLTextAreaElement>(
      `${form} [formcontrolname="${name}"]`,
    )!;
  }

  function type(field: HTMLInputElement | HTMLTextAreaElement, value: string) {
    field.value = value;
    field.dispatchEvent(new Event('input'));
  }

  /** Opens a choice list and picks the option with this text. */
  async function choose(select: Element, option: string) {
    select.querySelector<HTMLElement>('.mat-mdc-select-trigger')!.click();
    await stable();
    const found = await vi.waitFor(() => {
      // Closed panels can linger in the test DOM, so take the option of the newest panel.
      const match = Array.from(document.querySelectorAll<HTMLElement>('mat-option'))
        .reverse()
        .find((o) => o.textContent.trim() === option);
      expect(match, `option ${option}`).toBeDefined();
      return match!;
    });
    found.click();
    await stable();
  }

  const select = (name: string) =>
    document.querySelector(`app-product-form mat-select[formcontrolname="${name}"]`)!;

  it('lists products and opens one with its units and default warehouse', async () => {
    await openHammer();
    expect(text()).toContain('HAM-01 · Hammer');
    expect(text()).toContain('PCS · Piece');
    expect(text()).toContain('MAIN · Main warehouse');
    expect(link('TOOLS · Tools')).toBeDefined();
    expect(url()).toBe('/apps/inventory/products/p1');
  });

  it('filters by status and category through the address', async () => {
    await openProducts([HAMMER_ITEM]);
    expect(text()).toContain('1 product');
    expect(text()).toContain('Tools');

    (await button('Inactive')).click();
    (await request(`${PRODUCTS}${sorted(20)}&active=false`)).flush(page([]));
    await vi.waitFor(() => expect(text()).toContain('No products match these filters.'));

    await choose(document.querySelector('app-products mat-select')!, 'TOOLS · Tools');
    (await request(`${PRODUCTS}${sorted(20)}&active=false&categoryId=c1`)).flush(page([]));
    await vi.waitFor(() =>
      expect(url()).toBe('/apps/inventory/products?status=inactive&category=c1'),
    );
  });

  it('creates a product with another unit, or explains why it cannot', async () => {
    await openProducts([]);
    link('New product')!.click();
    await navigation();
    await options();
    (
      await request('/warehouse/warehouses?page=0&size=100&sort=code&direction=asc&active=true')
    ).flush(page([MAIN]));
    await published();
    const submit = await button('Create product');
    await stable();

    type(input('app-product-form', 'code'), 'ham-01');
    type(input('app-product-form', 'name'), 'Hammer');
    submit.click();
    await vi.waitFor(() => expect(text()).toContain('Choose the unit stock is counted in.'));
    http.expectNone(`${API}${PRODUCTS}`);

    await choose(select('baseUnitId'), 'PCS · Piece');
    await choose(select('categoryId'), 'TOOLS · Tools');
    await choose(select('defaultWarehouseId'), 'MAIN · Main warehouse');
    (await button('Add unit')).click();
    await stable();
    expect(text()).toContain('PCS in one');
    await choose(document.querySelector('.unit-row mat-select')!, 'BOX · Box');
    type(document.querySelector<HTMLInputElement>('.unit-row input')!, '0');
    submit.click();
    await vi.waitFor(() => expect(text()).toContain('Enter a number above 0'));

    type(document.querySelector<HTMLInputElement>('.unit-row input')!, '0.5');
    submit.click();
    (await request(PRODUCTS)).flush(
      { code: 'UNPROCESSABLE_CONTENT', detail: 'The factor 0.5 is finer than PCS allows.' },
      { status: 422, statusText: 'Unprocessable Content' },
    );
    await vi.waitFor(() => expect(text()).toContain('The factor 0.5 is finer than PCS allows.'));

    type(document.querySelector<HTMLInputElement>('.unit-row input')!, ' 12 ');
    (await button('Create product')).click();
    const creation = await request(PRODUCTS);
    expect(creation.request.body).toEqual({
      code: 'ham-01',
      name: 'Hammer',
      description: '',
      baseUnitId: 'u1',
      categoryId: 'c1',
      defaultWarehouseId: 'w1',
      units: [{ unitId: 'u2', factor: '12' }],
      customAttributes: {},
    });
    creation.flush(HAMMER);
    await navigation();
    (await request(`${PRODUCTS}/p1`)).flush(HAMMER);
    await published();
    await vi.waitFor(() => expect(text()).toContain('1 BOX = 12 PCS'));
    expect(url()).toBe('/apps/inventory/products/p1');
  }, 20_000);

  it('edits a product but never its code or base unit, and keeps an inactive warehouse', async () => {
    const closed = { ...MAIN, active: false };
    await openHammer();
    link('Edit')!.click();
    await navigation();
    await options();
    (
      await request('/warehouse/warehouses?page=0&size=100&sort=code&direction=asc&active=true')
    ).flush(page([]));
    (await request(`${PRODUCTS}/p1`)).flush({ ...HAMMER, defaultWarehouse: closed });
    await published();
    const save = await button('Save changes');
    await stable();
    expect((input('app-product-form', 'code') as HTMLInputElement).disabled).toBe(true);
    expect(select('baseUnitId').getAttribute('aria-disabled')).toBe('true');
    expect(text()).toContain('MAIN · Main warehouse (inactive)');
    expect(document.querySelector<HTMLInputElement>('.unit-row input')!.value).toBe('12');

    type(input('app-product-form', 'name'), 'Claw hammer');
    (await button('Remove unit 1')).click();
    save.click();
    const update = await request(`${PRODUCTS}/p1`);
    expect(update.request.method).toBe('PUT');
    expect(update.request.body).toEqual({
      name: 'Claw hammer',
      description: '',
      categoryId: 'c1',
      defaultWarehouseId: 'w1',
      units: [],
      customAttributes: {},
    });
    const changed = { ...HAMMER, name: 'Claw hammer', units: [] };
    update.flush(changed);
    await navigation();
    (await request(`${PRODUCTS}/p1`)).flush(changed);
    await published();
    await vi.waitFor(() => expect(text()).toContain('None. Counted only in PCS.'));
  });

  it('deactivates a product after confirmation and activates it again', async () => {
    await openHammer();
    (await button('Deactivate')).click();
    await vi.waitFor(() => expect(text()).toContain('Deactivate HAM-01?'));
    const confirm = await vi.waitFor(() => {
      const found = document.querySelector<HTMLButtonElement>(
        'mat-dialog-actions button:last-child',
      );
      expect(found).toBeTruthy();
      return found!;
    });
    confirm.click();
    (await request(`${PRODUCTS}/p1/deactivate`)).flush({ ...HAMMER, active: false });
    await vi.waitFor(() => expect(text()).toContain('Inactive. It cannot be chosen for new work.'));
    (await button('Activate')).click();
    (await request(`${PRODUCTS}/p1/activate`)).flush(HAMMER);
    await button('Deactivate');
  });

  it('says so when the user may not view warehouses', async () => {
    await openProducts([]);
    link('New product')!.click();
    await navigation();
    await options([], []);
    (
      await request('/warehouse/warehouses?page=0&size=100&sort=code&direction=asc&active=true')
    ).flush({ code: 'ACCESS_DENIED' }, { status: 403, statusText: 'Forbidden' });
    await published();
    await vi.waitFor(() =>
      expect(text()).toContain('You may not view warehouses, so none can be chosen here.'),
    );
    expect(link('Create a unit of measure')).toBeDefined();
  });

  it('creates a unit whose decimal places cannot change afterwards', async () => {
    await openMenu('Units of measure');
    (await request(`${UNITS}${sorted(20)}`)).flush(page([]));
    await vi.waitFor(() => expect(text()).toContain('for example PCS for pieces'));
    link('New unit')!.click();
    await navigation();
    const submit = await button('Create unit');
    await stable();
    type(input('app-unit-form', 'code'), 'box');
    type(input('app-unit-form', 'name'), 'Box');
    await choose(document.querySelector('app-unit-form mat-select')!, '2');
    submit.click();
    const creation = await request(UNITS);
    expect(creation.request.body).toEqual({ code: 'box', name: 'Box', decimalPlaces: 2 });
    creation.flush(BOX);
    await navigation();
    (await request(`${UNITS}/u2`)).flush(BOX);
    await vi.waitFor(() => expect(text()).toContain('Up to 2'));

    link('Edit')!.click();
    await navigation();
    (await request(`${UNITS}/u2`)).flush(BOX);
    const save = await button('Save changes');
    await stable();
    expect((input('app-unit-form', 'code') as HTMLInputElement).disabled).toBe(true);
    expect(document.querySelector('app-unit-form mat-select')!.getAttribute('aria-disabled')).toBe(
      'true',
    );
    type(input('app-unit-form', 'name'), 'Carton');
    save.click();
    const rename = await request(`${UNITS}/u2`);
    expect(rename.request.body).toEqual({ name: 'Carton' });
    rename.flush({ ...BOX, name: 'Carton' });
    await navigation();
    (await request(`${UNITS}/u2`)).flush({ ...BOX, name: 'Carton' });
    await vi.waitFor(() => expect(text()).toContain('BOX · Carton'));
  });

  it('creates a category and lists its products', async () => {
    await openMenu('Categories');
    (await request(`${CATEGORIES}${sorted(20)}`)).flush(page([]));
    link('New category')!.click();
    await navigation();
    const submit = await button('Create category');
    await stable();
    type(input('app-category-form', 'code'), 'tools');
    type(input('app-category-form', 'name'), 'Tools');
    submit.click();
    const creation = await request(CATEGORIES);
    expect(creation.request.body).toEqual({ code: 'tools', name: 'Tools', description: '' });
    creation.flush(TOOLS);
    await navigation();
    (await request(`${CATEGORIES}/c1`)).flush(TOOLS);
    await vi.waitFor(() => expect(text()).toContain('TOOLS · Tools'));

    link('View products')!.click();
    await navigation();
    (await request(`${PRODUCTS}${sorted(20)}&categoryId=c1`)).flush(page([HAMMER_ITEM]));
    await options();
    await published();
    await views();
    await vi.waitFor(() => expect(url()).toBe('/apps/inventory/products?category=c1'));
  });

  it('shows custom fields on the form, the product page and as list columns', async () => {
    const colour = {
      key: 'colour',
      label: 'Colour',
      description: null,
      type: 'CHOICE',
      required: true,
      position: 1,
      listColumn: true,
      maxLength: null,
      minimum: null,
      maximum: null,
      decimalPlaces: null,
      options: [
        { value: 'red', label: 'Red' },
        { value: 'blue', label: 'Navy blue' },
      ],
    };
    const warranty = {
      ...colour,
      key: 'warrantyMonths',
      label: 'Warranty months',
      type: 'INTEGER',
      required: false,
      position: 2,
      listColumn: false,
      minimum: 0,
      maximum: 120,
      options: [],
    };
    const fields = [colour, warranty];
    const blue = { ...HAMMER, customAttributes: { colour: 'blue', warrantyMonths: 24 } };

    await openMenu('Products');
    (await request(`${PRODUCTS}${sorted(20)}`)).flush(
      page([{ ...HAMMER_ITEM, customAttributes: { colour: 'blue', warrantyMonths: 24 } }]),
    );
    await options();
    await published(fields);
    await views();
    await vi.waitFor(() => expect(text()).toContain('Navy blue'));
    const headers = Array.from(document.querySelectorAll('app-products th')).map((th) =>
      th.textContent.trim(),
    );
    expect(headers).toEqual(['Code', 'Name', 'Category', 'Base unit', 'Colour', 'Status']);

    link('HAM-01')!.click();
    await navigation();
    (await request(`${PRODUCTS}/p1`)).flush(blue);
    await published(fields);
    await vi.waitFor(() => expect(text()).toContain('Additional details'));
    expect(text()).toContain('Navy blue');
    expect(text()).toContain('24');

    link('Edit')!.click();
    await navigation();
    await options();
    (
      await request('/warehouse/warehouses?page=0&size=100&sort=code&direction=asc&active=true')
    ).flush(page([MAIN]));
    (await request(`${PRODUCTS}/p1`)).flush(blue);
    await published(fields);
    const save = await button('Save changes');
    await stable();
    expect(
      document.querySelector<HTMLInputElement>('[data-field="warrantyMonths"] input')!.value,
    ).toBe('24');
    expect(text()).toContain('A whole number. From 0 to 120.');

    type(document.querySelector<HTMLInputElement>('[data-field="warrantyMonths"] input')!, '121');
    save.click();
    await vi.waitFor(() => expect(text()).toContain('From 0 to 120.'));
    http.expectNone(`${API}${PRODUCTS}/p1`);

    type(document.querySelector<HTMLInputElement>('[data-field="warrantyMonths"] input')!, '');
    await choose(document.querySelector('[data-field="colour"] mat-select')!, 'Red');
    save.click();
    const update = await request(`${PRODUCTS}/p1`);
    expect(update.request.body.customAttributes).toEqual({ colour: 'red' });
    update.flush(
      { code: 'UNPROCESSABLE_CONTENT', detail: 'Colour must be one of its options.' },
      { status: 422, statusText: 'Unprocessable Content' },
    );
    await vi.waitFor(() => expect(text()).toContain('Colour must be one of its options.'));
  }, 20_000);

  it('saves the list as a view, shows it again and hides columns', async () => {
    const stamp = {
      createdAt: STAMP.createdAt,
      updatedAt: STAMP.updatedAt,
      list: 'inventory.products',
    };
    const team = {
      ...stamp,
      id: 'v1',
      name: 'Team tools',
      shared: true,
      mine: false,
      editable: false,
      ownerName: 'kim',
      settings: { category: 'c1', columns: ['category', 'gone'] },
    };
    await openMenu('Products');
    (await request(`${PRODUCTS}${sorted(20)}`)).flush(page([HAMMER_ITEM]));
    await options();
    await published();
    await views([team]);
    await vi.waitFor(() => expect(text()).toContain('View: All products'));

    // A shared view: its category, and only the columns that still exist.
    (await button('Saved views')).click();
    await stable();
    (await button('Team tools')).click();
    (await request(`${PRODUCTS}${sorted(20)}&categoryId=c1`)).flush(page([HAMMER_ITEM]));
    await vi.waitFor(() =>
      expect(url()).toBe('/apps/inventory/products?view=v1&category=c1&columns=category'),
    );
    await vi.waitFor(() => expect(text()).toContain('View: Team tools'));
    const headers = () =>
      Array.from(document.querySelectorAll('app-products th')).map((th) => th.textContent.trim());
    expect(headers()).toEqual(['Code', 'Name', 'Category']);
    expect(text()).not.toContain('Rename or share');

    // Changing the list marks the view as changed; saving it as a new personal view.
    (await button('Inactive')).click();
    (await request(`${PRODUCTS}${sorted(20)}&active=false&categoryId=c1`)).flush(page([]));
    await vi.waitFor(() => expect(text()).toContain('View: Team tools (changed)'));
    (await button('Saved views')).click();
    await stable();
    (await button('Save as new view…')).click();
    await vi.waitFor(() => expect(text()).toContain('Save as new view'));
    await stable();
    const name = await vi.waitFor(() => {
      const found = document.querySelector<HTMLInputElement>('app-save-view-dialog input');
      expect(found).toBeTruthy();
      return found!;
    });
    expect(text()).not.toContain('Share with everyone');
    name.value = 'Old tools';
    name.dispatchEvent(new Event('input'));
    (await button('Save')).click();
    const creation = await request(VIEWS);
    expect(creation.request.body).toEqual({
      list: 'inventory.products',
      view: {
        name: 'Old tools',
        shared: false,
        settings: { status: 'inactive', category: 'c1', columns: ['category'] },
      },
    });
    const mine = {
      ...team,
      id: 'v2',
      name: 'Old tools',
      shared: false,
      mine: true,
      editable: true,
    };
    creation.flush(mine);
    await views([team, mine]);
    await vi.waitFor(() => expect(text()).toContain('View: Old tools'));

    // Columns: the status column comes back.
    (await button('Columns')).click();
    await stable();
    document
      .querySelectorAll<HTMLInputElement>('.mat-mdc-menu-panel input[type="checkbox"]')[2]
      .click();
    await vi.waitFor(() => expect(url()).toContain('columns=category,active'));
    await vi.waitFor(() => expect(headers()).toEqual(['Code', 'Name', 'Category', 'Status']));
    await vi.waitFor(() => expect(text()).toContain('View: Old tools (changed)'));
  }, 30_000);

  it('offers no changes to a user who may only read', async () => {
    await openHammer([READ]);
    expect(text()).not.toContain('New product');
    expect(link('Edit')).toBeUndefined();
    expect(text()).not.toContain('Deactivate');
  });
});
