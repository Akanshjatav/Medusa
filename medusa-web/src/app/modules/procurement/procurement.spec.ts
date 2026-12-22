import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ApplicationRef } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { createAppConfig } from '../../app.config';
import { TokenStore } from '../../core/auth/token-store';

const API = 'https://api.example/api/v1';
const ORDERS = '/procurement/purchase-orders';
const RECEIPTS = '/procurement/goods-receipts';
const SUPPLIER_OPTIONS = '/supplier/suppliers?page=0&size=100&sort=code&direction=asc&active=true';
const WAREHOUSE_OPTIONS =
  '/warehouse/warehouses?page=0&size=100&sort=code&direction=asc&active=true';
const RECEIPTS_OF_O1 = `${RECEIPTS}?page=0&size=100&sort=createdAt&direction=desc&purchaseOrderId=o1`;
const ACME = { id: 's1', code: 'ACME', name: 'Acme Tools', active: true };
const MAIN = { id: 'w1', code: 'MAIN', name: 'Main warehouse', active: true };
const HAMMER = { id: 'p1', code: 'HAM', name: 'Hammer', active: true };
const PCS = { id: 'u1', code: 'PCS', name: 'Piece' };
const BOX = { id: 'u2', code: 'BOX', name: 'Box' };
const READ = 'procurement.order.read';
const REQUEST = 'procurement.requisition.manage';
const MANAGE = 'procurement.order.manage';
const APPROVE = 'procurement.order.approve';
const RECEIVE = 'procurement.receipt.post';
const ENTRIES = ['requisitions', 'orders', 'receipts'].map((key) => ({
  moduleId: 'medusa-procurement',
  moduleName: 'Procurement',
  routeKey: `procurement.${key}`,
  label: key,
}));
const ORDER = {
  id: 'o1',
  number: 'PO-00001',
  status: 'SUBMITTED',
  supplier: ACME,
  warehouse: MAIN,
  currency: 'INR',
  total: 1510,
  expectedOn: '2027-01-15',
  supplierReference: 'Quote 77',
  note: null,
  requisition: null,
  lines: [
    {
      lineNumber: 1,
      product: HAMMER,
      unit: BOX,
      quantity: 3,
      unitPrice: 500,
      lineTotal: 1500,
      receivedQuantity: 0,
      note: null,
    },
    {
      lineNumber: 2,
      product: { id: 'p2', code: 'SAW', name: 'Saw', active: true },
      unit: PCS,
      quantity: 1,
      unitPrice: 10,
      lineTotal: 10,
      receivedQuantity: 0,
      note: null,
    },
  ],
  createdAt: '2026-12-22T10:00:00Z',
  updatedAt: '2026-12-22T10:00:00Z',
  createdBy: '1',
  submittedAt: '2026-12-22T10:05:00Z',
  submittedBy: '1',
  decidedAt: null,
  decidedBy: null,
  decisionNote: null,
  orderedAt: null,
  orderedBy: null,
  closedAt: null,
  closedBy: null,
};
const RECEIPT = {
  id: 'r1',
  number: 'GR-00001',
  status: 'DRAFT',
  purchaseOrder: { id: 'o1', number: 'PO-00001', status: 'ORDERED' },
  supplier: ACME,
  warehouse: MAIN,
  deliveryNote: 'DN-1',
  note: null,
  lines: [
    {
      lineNumber: 1,
      orderLine: 1,
      product: HAMMER,
      unit: BOX,
      quantity: 2,
      ordered: 3,
      received: 0,
    },
  ],
  createdAt: '2026-12-22T11:00:00Z',
  updatedAt: '2026-12-22T11:00:00Z',
  createdBy: '1',
  postedAt: null,
  postedBy: null,
  postingDate: null,
  stockDocumentId: null,
};

/** Uses the registry that the real application uses, so this also checks the registration. */
describe('the procurement module', () => {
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

  async function openOrder(order: object, permissions: string[]) {
    await login(permissions);
    await go('/apps/procurement/orders/o1');
    (await request(`${ORDERS}/o1`)).flush(order);
    (await request(RECEIPTS_OF_O1)).flush(page([]));
    await vi.waitFor(() => expect(text()).toContain('Products (2)'));
    await stable();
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

  it('lists purchase orders with their status and total', async () => {
    await login([READ]);
    await go('/apps/procurement/orders');
    (await request(SUPPLIER_OPTIONS)).flush(page([ACME]));
    (await request(`${ORDERS}?page=0&size=20&sort=createdAt&direction=desc`)).flush(page([ORDER]));
    await vi.waitFor(() => expect(text()).toContain('PO-00001'));
    expect(text()).toContain('ACME · Acme Tools');
    expect(text()).toContain('(Quote 77)');
    expect(text()).toContain('1,510.00');
    expect(text()).toContain('Waiting for approval');
    expect(text()).toContain('1 order');
    expect(text()).not.toContain('New order');
  });

  it('lets an approver approve a submitted order, and hides it from others', async () => {
    await openOrder(ORDER, [READ, APPROVE]);
    expect(text()).not.toContain('Back to draft');
    (await button('Approve')).click();
    const box = await dialog();
    await stable();
    type(await vi.waitFor(() => box.querySelector('textarea')!), ' Fine ');
    (await button('Approve', box)).click();
    const approval = await request(`${ORDERS}/o1/approve`);
    expect(approval.request.body).toEqual({ note: 'Fine' });
    approval.flush({
      ...ORDER,
      status: 'APPROVED',
      decidedAt: '2026-12-22T10:10:00Z',
      decidedBy: '9',
      decisionNote: 'Fine',
    });
    await vi.waitFor(() => expect(text()).toContain('“Fine”'));
    expect(text()).toContain('by another user');
    expect(text()).not.toContain('Mark as sent');
  });

  it('offers the author only to take a submitted order back', async () => {
    await openOrder(ORDER, [READ, MANAGE]);
    await button('Back to draft');
    expect(text()).not.toContain('Approve');
    expect(text()).toContain('Created');
    expect(text()).toContain('by you');
  });

  it('creates an order in the unit the supplier usually sells in', async () => {
    await login([READ, MANAGE]);
    await go('/apps/procurement/orders/new');
    (await request(WAREHOUSE_OPTIONS)).flush(page([MAIN]));
    (await request(SUPPLIER_OPTIONS)).flush(page([ACME]));
    await stable();
    await choose('mat-select[formcontrolname="supplierId"]', 'ACME · Acme Tools');
    await choose('mat-select[formcontrolname="warehouseId"]', 'MAIN · Main warehouse');
    const product = document.querySelector<HTMLInputElement>('app-product-field input')!;
    product.focus();
    product.dispatchEvent(new Event('focusin'));
    (
      await request(
        '/inventory/products?page=0&size=20&sort=code&direction=asc&active=true&search=',
      )
    ).flush(page([HAMMER]));
    await stable();
    await vi.waitFor(() => {
      const option = Array.from(document.querySelectorAll<HTMLElement>('mat-option')).find(
        (o) => o.textContent.trim() === 'HAM · Hammer',
      );
      expect(option).toBeDefined();
      option!.click();
    });
    (await request('/inventory/products/p1')).flush({
      id: 'p1',
      baseUnit: PCS,
      units: [{ unit: BOX, factor: 12 }],
    });
    (await request('/supplier/product-suppliers?productId=p1')).flush([
      { supplier: ACME, purchaseUnit: BOX },
    ]);
    await vi.waitFor(() => expect(text()).toContain('1 = 12 PCS'));
    type(document.querySelector('[formcontrolname="quantity"]')!, '3');
    type(document.querySelector('[formcontrolname="unitPrice"]')!, '500');
    await vi.waitFor(() => expect(text()).toContain('Total ₹1,500.00'));
    (await button('Save as draft')).click();
    const creation = await request(ORDERS);
    expect(creation.request.body).toEqual({
      supplierId: 's1',
      warehouseId: 'w1',
      currency: null,
      expectedOn: null,
      supplierReference: '',
      note: '',
      lines: [{ productId: 'p1', unitId: 'u2', quantity: '3', note: '', unitPrice: '500' }],
    });
    creation.flush({ ...ORDER, status: 'DRAFT' });
    await navigation();
    (await request(`${ORDERS}/o1`)).flush({ ...ORDER, status: 'DRAFT' });
    (await request(RECEIPTS_OF_O1)).flush(page([]));
    await button('Submit for approval');
    expect(url()).toBe('/apps/procurement/orders/o1');
  });

  async function receive(quantity: string) {
    await login([READ, RECEIVE]);
    await go('/apps/procurement/receipts/new?order=o1');
    (await request(`${ORDERS}/o1`)).flush({ ...ORDER, status: 'ORDERED' });
    await vi.waitFor(() => expect(text()).toContain('Receive goods for PO-00001'));
    await stable();
    type(document.querySelector('[aria-label="Received of line 1"]')!, quantity);
    (await button('Save and post')).click();
    const box = await dialog();
    await vi.waitFor(() => expect(box.textContent).toContain('This adds 2 BOX of HAM to MAIN'));
    (await button('Post', box)).click();
    const creation = await request(`${ORDERS}/o1/receipts`);
    expect(creation.request.body).toEqual({
      deliveryNote: '',
      note: '',
      lines: [{ orderLine: 1, quantity: '2' }],
    });
    creation.flush(RECEIPT);
    return request(`${RECEIPTS}/r1/post`);
  }

  it('receives goods and posts them', async () => {
    const posting = await receive('2');
    posting.flush({
      ...RECEIPT,
      status: 'POSTED',
      postedAt: '2026-12-22T11:01:00Z',
      postedBy: '1',
      postingDate: '2026-12-22',
      stockDocumentId: 'd1',
    });
    await navigation();
    (await request(`${RECEIPTS}/r1`)).flush({
      ...RECEIPT,
      status: 'POSTED',
      stockDocumentId: 'd1',
    });
    await vi.waitFor(() => expect(text()).toContain('Open in Inventory'));
    expect(text()).toContain('Posted');
    expect(text()).not.toContain('Edit');
    expect(url()).toBe('/apps/procurement/receipts/r1');
  });

  it('keeps the draft when posting is refused, and says why', async () => {
    const posting = await receive('2');
    posting.flush(
      { detail: 'Warehouse MAIN is inactive.', code: 'UNPROCESSABLE_CONTENT' },
      { status: 422, statusText: 'Unprocessable Content' },
    );
    await navigation();
    (await request(`${RECEIPTS}/r1`)).flush(RECEIPT);
    await vi.waitFor(() => expect(text()).toContain('Warehouse MAIN is inactive.'));
    await button('Post');
    expect(url()).toBe('/apps/procurement/receipts/r1');
  });

  it('makes a purchase order of an approved requisition', async () => {
    await login([READ, REQUEST, MANAGE]);
    await go('/apps/procurement/requisitions/q1');
    (await request('/procurement/requisitions/q1')).flush({
      id: 'q1',
      number: 'PR-00001',
      status: 'APPROVED',
      warehouse: MAIN,
      neededBy: null,
      note: null,
      lines: [{ lineNumber: 1, product: HAMMER, unit: PCS, quantity: 5, note: null }],
      purchaseOrder: null,
      createdAt: '2026-12-22T10:00:00Z',
      updatedAt: '2026-12-22T10:00:00Z',
      createdBy: '1',
      submittedAt: '2026-12-22T10:01:00Z',
      submittedBy: '1',
      decidedAt: '2026-12-22T10:02:00Z',
      decidedBy: '9',
      decisionNote: null,
    });
    (await button('Make purchase order')).click();
    const box = await dialog();
    (await request(SUPPLIER_OPTIONS)).flush(page([ACME]));
    await stable();
    await choose('mat-dialog-container mat-select', 'ACME · Acme Tools');
    (await button('Make purchase order', box)).click();
    const making = await request('/procurement/requisitions/q1/order');
    expect(making.request.body).toEqual({ supplierId: 's1' });
    making.flush({ ...ORDER, status: 'DRAFT' });
    await navigation();
    (await request(`${ORDERS}/o1`)).flush({ ...ORDER, status: 'DRAFT' });
    (await request(RECEIPTS_OF_O1)).flush(page([]));
    await vi.waitFor(() => expect(url()).toBe('/apps/procurement/orders/o1'));
  });
});
