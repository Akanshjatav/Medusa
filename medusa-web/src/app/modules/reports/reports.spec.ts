import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ApplicationRef } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { RouterTestingHarness } from '@angular/router/testing';
import { createAppConfig } from '../../app.config';
import { TokenStore } from '../../core/auth/token-store';
import { thisMonth } from './reports-api';

const API = 'https://api.example/api/v1';
const OPTIONS = 'page=0&size=100&sort=code&direction=asc&active=true';
const MAIN = { id: 'w1', code: 'MAIN', name: 'Main warehouse' };
const HAMMER = { id: 'p1', code: 'HAM', name: 'Hammer' };
const ENTRIES = ['stock', 'movements', 'purchases', 'sales'].map((key) => ({
  moduleId: 'medusa-reports',
  moduleName: 'Reports',
  routeKey: `reports.${key}`,
  label: key,
}));
const STOCK = {
  rows: [
    {
      productId: 'p1',
      productCode: 'HAM',
      productName: 'Hammer',
      unitCode: 'PCS',
      warehouseId: 'w1',
      warehouseCode: 'MAIN',
      warehouseName: 'Main warehouse',
      onHand: 28,
      reserved: 3,
      inspection: 1,
      blocked: 0,
      available: 24,
      values: [{ currency: 'INR', unitPrice: 11, value: 308 }],
    },
    {
      productId: 'p3',
      productCode: 'NAIL',
      productName: 'Nail',
      unitCode: 'PCS',
      warehouseId: 'w1',
      warehouseCode: 'MAIN',
      warehouseName: 'Main warehouse',
      onHand: 100,
      reserved: 0,
      inspection: 0,
      blocked: 0,
      available: 100,
      values: [],
    },
  ],
  totalRows: 2,
  valued: true,
  totals: [{ currency: 'INR', unitPrice: null, value: 308 }],
  unpriced: 1,
};

/** Uses the registry that the real application uses, so this also checks the registration. */
describe('the reports module', () => {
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
  const stable = () => TestBed.inject(ApplicationRef).whenStable();
  const request = (path: string) =>
    vi.waitFor(() => http.expectOne(`${API}${path}`), { timeout: 5000 });
  const page = (items: unknown[]) => ({ items, page: 0, size: 100, totalItems: items.length });
  const navigation = async () => (await request('/platform/navigation')).flush(ENTRIES);

  async function open(address: string) {
    TestBed.inject(TokenStore).set('token-1', new Date(Date.now() + 60_000).toISOString());
    const start = harness.navigateByUrl(address);
    (await request('/auth/me')).flush({
      id: '1',
      username: 'sam',
      email: 'sam@example.com',
      organization: { id: '2', code: 'acme', name: 'Acme Ltd' },
      roles: [],
      permissions: ['reports.stock.read', 'reports.sales.read'],
    });
    await navigation();
    await start;
    // The module guard and then the shell each load the navigation once.
    await navigation();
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

  async function choose(select: string, option: string) {
    Array.from(document.querySelectorAll<HTMLElement>('mat-form-field'))
      .find((field) => field.textContent.includes(select))!
      .querySelector<HTMLElement>('.mat-mdc-select-trigger')!
      .click();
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

  it('shows stock with its value, filters it, and downloads every row', async () => {
    await open('/apps/reports/stock');
    (await request('/reports/stock')).flush(STOCK);
    (await request(`/warehouse/warehouses?${OPTIONS}`)).flush(page([MAIN]));
    (await request(`/inventory/products?${OPTIONS}`)).flush(page([HAMMER]));
    await vi.waitFor(() => expect(text()).toContain('Value: INR 308.00'));
    expect(text()).toContain('1 without a price');
    expect(text()).toContain('No price');
    expect(text()).toContain('INR 11.00');

    await choose('Warehouse', 'MAIN · Main warehouse');
    (await request('/reports/stock?warehouseId=w1')).flush({
      ...STOCK,
      rows: [STOCK.rows[0]],
      totalRows: 1,
    });
    await vi.waitFor(() => expect(text()).toContain('1 row'));

    vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:report');
    vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => undefined);
    const click = vi
      .spyOn(HTMLAnchorElement.prototype, 'click')
      .mockImplementation(() => undefined);
    (await button('Download CSV')).click();
    const csv = await request('/reports/stock.csv?warehouseId=w1');
    csv.flush('Product code,Product\r\nHAM,Hammer\r\n', {
      headers: { 'Content-Disposition': 'attachment; filename="stock-on-hand.csv"' },
    });
    await stable();
    expect(document.querySelector('.error')!.textContent.trim()).toBe('');
    await vi.waitFor(() => expect(click).toHaveBeenCalled());
    expect((click.mock.contexts[0] as HTMLAnchorElement).download).toBe('stock-on-hand.csv');
    vi.restoreAllMocks();
  });

  it('says when stock has no values because Procurement is off', async () => {
    await open('/apps/reports/stock');
    (await request('/reports/stock')).flush({ ...STOCK, valued: false, totals: [], unpriced: 2 });
    (await request(`/warehouse/warehouses?${OPTIONS}`)).flush(
      {},
      { status: 403, statusText: 'Forbidden' },
    );
    (await request(`/inventory/products?${OPTIONS}`)).flush(page([]));
    await vi.waitFor(() => expect(text()).toContain('the Procurement module is switched off'));
    expect(text()).not.toContain('Average price');
  });

  it('shows sales by customer, then by product, for this month', async () => {
    const { from, to } = thisMonth();
    await open('/apps/reports/sales');
    (await request(`/reports/sales?from=${from}&to=${to}&by=CUSTOMER`)).flush({
      by: 'CUSTOMER',
      totalRows: 1,
      rows: [
        {
          customerId: 'c1',
          customerCode: 'SHOP',
          customerName: 'Shop',
          productId: 'p1',
          productCode: 'HAM',
          productName: 'Hammer',
          unitCode: 'PCS',
          ordered: 10,
          dispatched: 10,
          returned: 2,
        },
      ],
    });
    (await request(`/sales/customers?${OPTIONS}`)).flush(page([]));
    (await request(`/inventory/products?${OPTIONS}`)).flush(page([HAMMER]));
    await vi.waitFor(() => expect(text()).toContain('SHOP · Shop'));
    expect(text()).toContain('10 PCS');

    (await button('By product')).click();
    (await request(`/reports/sales?from=${from}&to=${to}&by=PRODUCT`)).flush({
      by: 'PRODUCT',
      totalRows: 1,
      rows: [
        {
          customerId: null,
          customerCode: null,
          customerName: null,
          productId: 'p1',
          productCode: 'HAM',
          productName: 'Hammer',
          unitCode: 'PCS',
          ordered: 10,
          dispatched: 10,
          returned: 2,
        },
      ],
    });
    await vi.waitFor(() => expect(text()).not.toContain('SHOP · Shop'));
    expect(text()).toContain('HAM · Hammer');
  });
});
