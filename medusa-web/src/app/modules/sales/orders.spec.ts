import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ApplicationRef } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { createAppConfig } from '../../app.config';
import { TokenStore } from '../../core/auth/token-store';
import { choiceInput, choiceSearch, pickChoice } from '../../core/ui/choice-field.testing';

const API = 'https://api.example/api/v1';
const ORDERS = '/sales/orders';
const LIST = `${ORDERS}?page=0&size=20&sort=createdAt&direction=desc`;
const ENTRIES = [
  {
    moduleId: 'medusa-sales',
    moduleName: 'Sales',
    routeKey: 'sales.orders',
    label: 'Sales orders',
  },
  {
    moduleId: 'medusa-sales',
    moduleName: 'Sales',
    routeKey: 'sales.dispatches',
    label: 'Dispatches',
  },
  {
    moduleId: 'medusa-sales',
    moduleName: 'Sales',
    routeKey: 'sales.returns',
    label: 'Customer returns',
  },
];
const READ = 'sales.order.read';
const MANAGE = 'sales.order.manage';
const DISPATCH = 'sales.dispatch.manage';
const RETURN = 'sales.return.manage';

const SHOP = { id: 'c1', code: 'SHOP', name: 'Corner Shop', active: true };
const MAIN = { id: 'w1', code: 'MAIN', name: 'Main', active: true };
const PCS = { id: 'u1', code: 'PCS', name: 'Piece' };
const BOX = { id: 'u2', code: 'BOX', name: 'Box' };
const LINE = {
  lineNumber: 1,
  product: { id: 'p1', code: 'HAM', name: 'Hammer', active: true },
  unit: BOX,
  quantity: 3,
  baseUnit: PCS,
  baseQuantity: null,
  reserved: 0,
  dispatched: 0,
  returned: 0,
  shortfall: 0,
  note: null,
};
const DRAFT = {
  id: 'o1',
  number: 'SO-00001',
  status: 'DRAFT',
  customer: SHOP,
  warehouse: MAIN,
  requestedOn: null,
  customerReference: 'PO-778',
  note: null,
  address: {
    label: 'Store',
    line1: '5 Station Road',
    line2: null,
    city: 'Mumbai',
    region: null,
    postalCode: null,
    country: 'IN',
  },
  fullyReserved: false,
  lines: [LINE],
  createdAt: '2026-12-23T10:00:00Z',
  updatedAt: '2026-12-23T10:00:00Z',
  createdBy: '1',
  confirmedAt: null,
  confirmedBy: null,
  cancelledAt: null,
  cancelledBy: null,
  closedAt: null,
  closedBy: null,
  dispatches: [],
  returns: [],
};
const PARTLY = {
  ...DRAFT,
  status: 'CONFIRMED',
  confirmedAt: '2026-12-23T10:05:00Z',
  confirmedBy: '1',
  lines: [{ ...LINE, baseQuantity: 36, reserved: 30, shortfall: 6 }],
};
const DISPATCHED = {
  ...PARTLY,
  status: 'DISPATCHED',
  fullyReserved: false,
  lines: [{ ...LINE, baseQuantity: 36, reserved: 0, dispatched: 36, shortfall: 0 }],
  dispatches: [{ id: 'd1', number: 'DN-00001', status: 'POSTED', postingDate: '2026-12-23' }],
};
const MOVEMENT = {
  id: 'd1',
  number: 'DN-00001',
  status: 'DRAFT',
  order: { id: 'o1', number: 'SO-00001', status: 'CONFIRMED' },
  customer: SHOP,
  warehouse: MAIN,
  address: DRAFT.address,
  carrierReference: null,
  note: null,
  lines: [
    {
      lineNumber: 1,
      orderLine: 1,
      product: LINE.product,
      baseUnit: PCS,
      quantity: 30,
      ordered: 36,
      reserved: 30,
      dispatched: 0,
    },
  ],
  createdAt: '2026-12-23T10:10:00Z',
  updatedAt: '2026-12-23T10:10:00Z',
  createdBy: '1',
  postedAt: null,
  postedBy: null,
  postingDate: null,
  stockDocumentId: null,
};

/** Uses the registry that the real application uses, so this also checks the registration. */
describe('the sales order pages', () => {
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

  const text = () => document.body.textContent.replace(/\s+/g, ' ');
  const url = () => TestBed.inject(Router).url;
  const stable = () => TestBed.inject(ApplicationRef).whenStable();
  const request = (path: string) =>
    vi.waitFor(() => http.expectOne(`${API}${path}`), { timeout: 5000 });
  const picker = { request, stable };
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

  async function openOrder(order: object, permissions: string[]) {
    await login(permissions);
    await go('/apps/sales/orders/o1');
    (await request(`${ORDERS}/o1`)).flush(order);
    await vi.waitFor(() => expect(text()).toContain('Products (1)'));
    await stable();
  }

  function link(label: string) {
    return Array.from(document.querySelectorAll('a')).find((a) => a.textContent.trim() === label);
  }

  function button(label: string, within: HTMLElement = document.body) {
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

  function type(field: HTMLInputElement, value: string) {
    field.value = value;
    field.dispatchEvent(new Event('input'));
  }

  it('picks the customer by searching, and the only warehouse at once', async () => {
    await login([READ, MANAGE]);
    await go('/apps/sales/orders/new');
    (await request(choiceSearch('/warehouse/warehouses'))).flush(page([MAIN]));
    await vi.waitFor(() => expect(choiceInput('Warehouse').value).toBe('MAIN · Main'));
    (await button('Save as draft')).click();
    await vi.waitFor(() => expect(text()).toContain('Choose a customer from the list.'));

    await pickChoice(picker, 'Customer', '/sales/customers', [SHOP], 'SHOP · Corner Shop');
    (await request('/sales/customers/c1')).flush({ ...SHOP, addresses: [] });
    await vi.waitFor(() => expect(text()).not.toContain('Choose a customer from the list.'));
    expect(choiceInput('Customer').value).toBe('SHOP · Corner Shop');
  });

  it('lists orders and marks those that are short of stock', async () => {
    await login([READ, MANAGE]);
    await vi.waitFor(() => expect(link('Sales orders')).toBeDefined());
    link('Sales orders')!.click();
    await navigation();
    (await request(LIST)).flush(
      page([
        { ...PARTLY, lineCount: 1, fullyReserved: false },
        { ...DRAFT, id: 'o2', number: 'SO-00002', lineCount: 1 },
      ]),
    );
    await vi.waitFor(() => expect(text()).toContain('SO-00002'));
    expect(text()).toContain('SHOP · Corner Shop (PO-778)');
    expect(text()).toContain('Confirmed');
    expect(text()).toContain('Short');
    expect(link('New order')).toBeDefined();
  });

  it('asks before confirming a short order with what is available', async () => {
    await openOrder(DRAFT, [READ, MANAGE, DISPATCH]);
    expect(text()).toContain('5 Station Road');
    (await button('Confirm')).click();
    (await request(`${ORDERS}/o1/confirm`)).flush(
      { detail: 'Not enough available stock of HAM: 30 of 36.', code: 'CONFLICT' },
      { status: 409, statusText: 'Conflict' },
    );
    const box = await dialog();
    await vi.waitFor(() =>
      expect(box.textContent).toContain('Not enough available stock of HAM: 30 of 36.'),
    );
    (await button('Reserve what is available', box)).click();
    const partial = await request(`${ORDERS}/o1/confirm`);
    expect(partial.request.body).toEqual({ partial: true });
    partial.flush(PARTLY);
    await vi.waitFor(() => expect(text()).toContain('Some stock is short'));
    await button('Reserve shortfall');
    expect(link('Dispatch')).toBeDefined();
    expect(text()).toContain('(36 PCS)');
  });

  it('shows no actions to someone who may only look', async () => {
    await openOrder(PARTLY, [READ]);
    expect(link('Dispatch')).toBeUndefined();
    expect(text()).not.toContain('Reserve shortfall');
    expect(text()).not.toContain('Cancel order');
  });

  it('dispatches the reserved stock and posts it', async () => {
    await login([READ, DISPATCH]);
    await go('/apps/sales/dispatches/new?order=o1');
    (await request(`${ORDERS}/o1`)).flush(PARTLY);
    await vi.waitFor(() => expect(text()).toContain('Dispatch goods for SO-00001'));
    await stable();
    const quantity = document.querySelector<HTMLInputElement>('[aria-label="Quantity of line 1"]')!;
    expect(quantity.value).toBe('30');
    (await button('Save and post')).click();
    const box = await dialog();
    await vi.waitFor(() =>
      expect(box.textContent).toContain('This takes 30 PCS of HAM out of MAIN'),
    );
    (await button('Post', box)).click();
    const creation = await request(`${ORDERS}/o1/dispatches`);
    expect(creation.request.body).toEqual({
      carrierReference: '',
      note: '',
      lines: [{ orderLine: 1, quantity: '30' }],
    });
    creation.flush(MOVEMENT);
    (await request('/sales/dispatches/d1/post')).flush({
      ...MOVEMENT,
      status: 'POSTED',
      postedAt: '2026-12-23T10:11:00Z',
      postedBy: '1',
      postingDate: '2026-12-23',
      stockDocumentId: 's1',
    });
    await navigation();
    (await request('/sales/dispatches/d1')).flush({
      ...MOVEMENT,
      status: 'POSTED',
      stockDocumentId: 's1',
    });
    await vi.waitFor(() => expect(text()).toContain('Open in Inventory'));
    expect(text()).toContain('0 of 36, still reserved 30');
    expect(url()).toBe('/apps/sales/dispatches/d1');
  });

  it('needs a reason for a return and puts the goods back', async () => {
    await login([READ, RETURN]);
    await go('/apps/sales/returns/new?order=o1');
    (await request(`${ORDERS}/o1`)).flush(DISPATCHED);
    await vi.waitFor(() => expect(text()).toContain('Record a return for SO-00001'));
    await stable();
    const quantity = document.querySelector<HTMLInputElement>('[aria-label="Quantity of line 1"]')!;
    expect(quantity.value).toBe('');
    type(quantity, '5');
    (await button('Save draft')).click();
    await vi.waitFor(() => expect(text()).toContain('Say why the goods came back'));
    http.expectNone(`${API}${ORDERS}/o1/returns`);

    type(
      document.querySelector<HTMLInputElement>('app-sales-movement-form input[required]')!,
      'Damaged',
    );
    (await button('Save draft')).click();
    const creation = await request(`${ORDERS}/o1/returns`);
    expect(creation.request.body).toEqual({
      reason: 'Damaged',
      customerReference: '',
      note: '',
      lines: [{ orderLine: 1, quantity: '5' }],
    });
    creation.flush({
      ...MOVEMENT,
      id: 'r1',
      number: 'RT-00001',
      reason: 'Damaged',
      customerReference: null,
      lines: [{ ...MOVEMENT.lines[0], quantity: 5, dispatched: 36, returned: 0 }],
    });
    await navigation();
    (await request('/sales/returns/r1')).flush({
      ...MOVEMENT,
      id: 'r1',
      number: 'RT-00001',
      reason: 'Damaged',
      customerReference: null,
      lines: [{ ...MOVEMENT.lines[0], quantity: 5, dispatched: 36, returned: 0 }],
    });
    await vi.waitFor(() => expect(text()).toContain('0 of 36 dispatched'));
    (await button('Post')).click();
    const box = await dialog();
    await vi.waitFor(() =>
      expect(box.textContent).toContain('This puts 5 PCS of HAM back into MAIN'),
    );
    (await button('Post', box)).click();
    (await request('/sales/returns/r1/post')).flush({
      ...MOVEMENT,
      id: 'r1',
      number: 'RT-00001',
      status: 'POSTED',
      reason: 'Damaged',
      stockDocumentId: 's2',
      lines: [{ ...MOVEMENT.lines[0], quantity: 5, dispatched: 36, returned: 5 }],
    });
    await vi.waitFor(() => expect(text()).toContain('5 of 36 dispatched'));
    expect(url()).toBe('/apps/sales/returns/r1');
  });
});
