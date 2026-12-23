import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ApplicationRef } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { createAppConfig } from '../../app.config';
import { TokenStore } from '../../core/auth/token-store';

const API = 'https://api.example/api/v1';
const DOCUMENTS = '/inventory/stock-documents';
const WAREHOUSES = '/warehouse/warehouses?page=0&size=100&sort=code&direction=asc';
const PRODUCT_SEARCH = '/inventory/products?page=0&size=20&sort=code&direction=asc';
const LEVELS = '/inventory/balances?page=0&size=20&sort=product&direction=asc';
const PCS = { id: 'u1', code: 'PCS', name: 'Piece', decimalPlaces: 0 };
const BOX = { id: 'u2', code: 'BOX', name: 'Box', decimalPlaces: 0 };
const MAIN = { id: 'w1', code: 'MAIN', name: 'Main warehouse', active: true };
const HAMMER_ITEM = { id: 'p1', code: 'HAM-01', name: 'Hammer', active: true };
const HAMMER = {
  ...HAMMER_ITEM,
  baseUnit: PCS,
  defaultWarehouse: null,
  units: [{ unit: BOX, factor: 12.0 }],
};
const LEVEL = {
  product: HAMMER_ITEM,
  warehouse: MAIN,
  onHand: 1024.5,
  reserved: 24,
  inspection: 5,
  blocked: 2,
  available: 993.5,
  unit: PCS,
  updatedAt: '2026-12-21T08:00:00Z',
};
const RECEIPT = {
  id: 'd1',
  type: 'RECEIPT',
  status: 'POSTED',
  reversesId: null,
  reversedByIds: [] as string[],
  reversed: false,
  madeByModule: false,
  warehouse: MAIN,
  reference: 'DN-1042',
  note: null,
  postingDate: '2026-12-21',
  postedAt: '2026-12-21T08:00:00Z',
  postedBy: '1',
  cancelledAt: null,
  cancelledBy: null,
  createdAt: '2026-12-21T08:00:00Z',
  createdBy: '1',
  lines: [
    {
      lineNumber: 1,
      product: HAMMER_ITEM,
      direction: 'IN',
      quantity: 2,
      unit: BOX,
      baseQuantity: 24,
      baseUnit: PCS,
      reversedQuantity: 0,
    },
  ],
};
const DRAFT = {
  ...RECEIPT,
  status: 'DRAFT',
  postingDate: null,
  postedAt: null,
  postedBy: null,
};
const CHECK = '/inventory/reconciliation';
const ALL_WELL = {
  checkedAt: '2026-12-21T08:00:00Z',
  checkedStocks: 148,
  totalDiscrepancies: 0,
  reservationDiscrepancies: 0,
  holdDiscrepancies: 0,
  discrepancies: [],
};
const WRONG = {
  ...ALL_WELL,
  totalDiscrepancies: 2,
  reservationDiscrepancies: 0,
  holdDiscrepancies: 0,
  discrepancies: [
    {
      product: HAMMER_ITEM,
      warehouse: MAIN,
      locationId: null,
      expected: 20,
      recorded: 17,
      difference: -3,
      unit: PCS,
    },
  ],
};
const ENTRIES = [
  ['inventory.stock', 'Stock'],
  ['inventory.stock-documents', 'Stock documents'],
  ['inventory.movements', 'Movements'],
  ['inventory.stock-check', 'Stock check'],
].map(([routeKey, label]) => ({
  moduleId: 'medusa-inventory',
  moduleName: 'Inventory',
  routeKey,
  label,
}));
const READ = ['inventory.catalog.read', 'inventory.stock.read'];
const ALL = [
  ...READ,
  'inventory.stock.receive',
  'inventory.stock.issue',
  'inventory.stock.adjust',
  'inventory.stock.reverse',
  'inventory.stock.repair',
];

/** Uses the registry that the real application uses, so this also checks the registration. */
describe('the stock pages', () => {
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
  const shows = (part: string) => vi.waitFor(() => expect(text()).toContain(part));

  /** Logs in on the dashboard, as a user does, and then opens an address. */
  async function open(path: string, permissions = ALL) {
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
    await stable();
    const done = harness.navigateByUrl(`/apps/inventory/${path}`);
    await navigation();
    await done;
  }

  async function openDocument(document: object, permissions = ALL) {
    await open('stock-documents/d1', permissions);
    (await request(`${DOCUMENTS}/d1`)).flush(document);
    await shows('Receipt · DN-1042');
    await stable();
  }

  function link(label: string) {
    return Array.from(document.querySelectorAll('a')).find((a) => a.textContent.trim() === label);
  }

  function buttons(label: string) {
    return Array.from(document.querySelectorAll('button')).filter(
      (b) => (b.ariaLabel ?? b.textContent.trim()) === label && !b.disabled,
    );
  }

  /** Clicks the newest button with this text: the one in a dialog, when one is open. */
  async function click(label: string) {
    const found = await vi.waitFor(() => {
      const last = buttons(label).at(-1);
      expect(last, `button ${label}`).toBeDefined();
      return last!;
    });
    found.click();
    await stable();
  }

  function type(selector: string, value: string) {
    const field = document.querySelector<HTMLInputElement | HTMLTextAreaElement>(selector)!;
    field.value = value;
    field.dispatchEvent(new Event('input'));
  }

  async function pick(option: string) {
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

  async function choose(name: string, option: string) {
    document
      .querySelector<HTMLElement>(`mat-select[formcontrolname="${name}"] .mat-mdc-select-trigger`)!
      .click();
    await stable();
    await pick(option);
  }

  async function chooseHammer(search = `${PRODUCT_SEARCH}&active=true`) {
    const field = document.querySelector<HTMLInputElement>('app-product-picker input')!;
    field.focus();
    field.dispatchEvent(new Event('focusin'));
    (await request(search)).flush(page([HAMMER_ITEM]));
    await stable();
    await pick('HAM-01 · Hammer');
  }

  async function openForm(command: string) {
    await open(`stock/${command}`);
    (await request(`${WAREHOUSES}&active=true`)).flush(page([MAIN]));
    await stable();
  }

  it('lists stock, filters it by product and opens its movements', async () => {
    await open('stock');
    (await request(WAREHOUSES)).flush(page([MAIN]));
    (await request(LEVELS)).flush(page([LEVEL]));
    await shows('1,024.5 PCS');
    await stable();
    const cells = Array.from(document.querySelectorAll('td'), (cell) => cell.textContent.trim());
    expect(cells).toEqual(expect.arrayContaining(['24', '5', '2', '993.5']));
    expect(document.body.textContent).toContain('Inspection');

    await chooseHammer(PRODUCT_SEARCH);
    (await request(`${LEVELS}&productId=p1`)).flush(page([LEVEL]));
    await vi.waitFor(() => expect(url()).toBe('/apps/inventory/stock?product=p1'));
    await stable();

    link('HAM-01 · Hammer')!.click();
    await navigation();
    (await request(WAREHOUSES)).flush(page([MAIN]));
    (await request('/inventory/products/p1')).flush(HAMMER);
    (
      await request(
        '/inventory/movements?page=0&size=20&direction=desc&productId=p1&warehouseId=w1',
      )
    ).flush(
      page([
        {
          id: 'm1',
          documentId: 'd1',
          documentType: 'RECEIPT',
          product: HAMMER_ITEM,
          warehouse: MAIN,
          quantity: 24,
          unit: PCS,
          postingDate: '2026-12-21',
        },
      ]),
    );
    await shows('+24 PCS');
    expect(text()).toContain('Dec 21, 2026');
    expect(url()).toBe('/apps/inventory/movements?product=p1&warehouse=w1');
  });

  it('receives stock, and sends the same key again when an answer was lost', async () => {
    await openForm('receive');
    await click('Receive stock');
    await shows('Choose a warehouse.');
    expect(text()).toContain('Choose a product from the list.');

    await choose('warehouseId', 'MAIN · Main warehouse');
    type('[formcontrolname="reference"]', 'DN-1042');
    await chooseHammer();
    (await request('/inventory/products/p1')).flush(HAMMER);
    await vi.waitFor(() =>
      expect(document.querySelector('[formcontrolname="unitId"]')!.textContent).toContain('PCS'),
    );
    await choose('unitId', 'BOX');
    type('[formcontrolname="quantity"]', ' 2 ');
    await shows('= 24 PCS');

    await click('Receive stock');
    const lost = await request('/inventory/receipts');
    expect(lost.request.body).toEqual({
      warehouseId: 'w1',
      reference: 'DN-1042',
      note: '',
      draft: false,
      lines: [{ productId: 'p1', unitId: 'u2', quantity: '2' }],
    });
    const key = lost.request.headers.get('Idempotency-Key');
    expect(key).toMatch(/^[0-9a-f]{32}$/);
    lost.error(new ProgressEvent('error'));
    await shows('The server cannot be reached.');

    await click('Receive stock');
    const again = await request('/inventory/receipts');
    expect(again.request.headers.get('Idempotency-Key')).toBe(key);
    again.flush(RECEIPT, { status: 201, statusText: 'Created' });
    await navigation();
    (await request(`${DOCUMENTS}/d1`)).flush(RECEIPT);
    await shows('Receipt · DN-1042');
    expect(text()).toContain('Posted');
    expect(url()).toBe('/apps/inventory/stock-documents/d1');
  });

  it('adjusts stock only with a reason, and explains a refusal', async () => {
    await openForm('adjust');
    await choose('warehouseId', 'MAIN · Main warehouse');
    await chooseHammer();
    (await request('/inventory/products/p1')).flush(HAMMER);
    await vi.waitFor(() =>
      expect(document.querySelector('[formcontrolname="unitId"]')!.textContent).toContain('PCS'),
    );
    await choose('direction', 'Remove');
    type('[formcontrolname="quantity"]', '3');
    await click('Adjust stock');
    await shows('Explain why stock is adjusted');

    type('[formcontrolname="note"]', 'Stock count');
    await click('Save as draft');
    const sent = await request('/inventory/adjustments');
    expect(sent.request.body).toMatchObject({
      note: 'Stock count',
      draft: true,
      lines: [{ productId: 'p1', unitId: 'u1', quantity: '3', direction: 'OUT' }],
    });
    sent.flush(
      { code: 'UNPROCESSABLE_CONTENT', detail: 'Not enough stock.' },
      { status: 422, statusText: 'Unprocessable Content' },
    );
    await shows('Not enough stock.');
  });

  it('filters the documents and shows a reversed one as reversed', async () => {
    const query = `${DOCUMENTS}?page=0&size=20&sort=createdAt&direction=desc`;
    await open('stock-documents');
    (await request(WAREHOUSES)).flush(page([MAIN]));
    (await request(query)).flush(
      page([
        { ...RECEIPT, reversed: true, partlyReversed: false },
        { ...RECEIPT, id: 'd3', partlyReversed: true },
      ]),
    );
    await shows('Partly reversed');
    expect(Array.from(document.querySelectorAll('.chip.bad'), (c) => c.textContent)).toEqual([
      'Reversed',
      'Partly reversed',
    ]);
    await click('Draft');
    (await request(`${query}&status=DRAFT`)).flush(page([]));
    await shows('No stock documents match these filters.');
  });

  it('reverses chosen quantities with a reason and opens the reversal', async () => {
    const saw = { ...HAMMER_ITEM, id: 'p2', code: 'SAW-02', name: 'Hand saw' };
    const line = RECEIPT.lines[0];
    const receipt = {
      ...RECEIPT,
      reversedByIds: ['d8', 'd9'],
      lines: [
        { ...line, reversedQuantity: 7 },
        { ...line, lineNumber: 2, product: saw, quantity: 5, unit: PCS, baseQuantity: 5 },
        { ...line, lineNumber: 3, reversedQuantity: 24 },
      ],
    };
    await openDocument(receipt);
    expect(text()).toContain('2 BOX');
    expect(text()).toContain('+24 PCS');
    expect(text()).toContain('Partly reversed');
    expect(text()).toContain('7 PCS');
    expect(link('Reversal 2')!.getAttribute('href')).toBe('/apps/inventory/stock-documents/d9');

    link('Reverse')!.click();
    await navigation();
    (await request(`${DOCUMENTS}/d1`)).flush(receipt);
    await shows('Reverse receipt');
    await stable();
    // The third line is reversed already, so only two are offered, filled in with what is left.
    const fields = () => Array.from(document.querySelectorAll<HTMLInputElement>('.lines input'));
    expect(fields().map((field) => field.value)).toEqual(['17', '5']);

    await click('Reverse');
    await shows('Explain why it is reversed');
    type('app-stock-reverse textarea', ' Wrong quantity ');
    for (const wrong of ['18', '1.5', '-1', '']) {
      type('.lines input', wrong);
      await click('Reverse');
      await shows('Enter 0 to 17, whole numbers only.');
    }
    type('.lines input', '0');
    type('.lines tr:nth-child(2) input', '0');
    await click('Reverse');
    await shows('Enter a quantity above 0 for at least one product.');

    type('.lines input', ' 10 ');
    await click('Reverse');
    const refused = await request(`${DOCUMENTS}/d1/reverse`);
    expect(refused.request.body).toEqual({
      note: 'Wrong quantity',
      lines: [{ lineNumber: 1, quantity: '10' }],
    });
    refused.flush(
      { code: 'UNPROCESSABLE_CONTENT', detail: 'Not enough stock of HAM-01.' },
      { status: 422, statusText: 'Unprocessable Content' },
    );
    await shows('Not enough stock of HAM-01.');
    await click('Reverse');
    const sent = await request(`${DOCUMENTS}/d1/reverse`);
    expect(sent.request.headers.get('Idempotency-Key')).toBe(
      refused.request.headers.get('Idempotency-Key'),
    );
    const reversal = { ...RECEIPT, id: 'd2', type: 'REVERSAL', reference: null, reversesId: 'd1' };
    sent.flush(reversal);
    await navigation();
    (await request(`${DOCUMENTS}/d2`)).flush(reversal);
    await shows('View the original document');
    expect(link('Reverse')).toBeUndefined();
  });

  it('offers no reversal when nothing is left or the user may not', async () => {
    await open('stock-documents/d1/reverse');
    (await request(`${DOCUMENTS}/d1`)).flush({ ...RECEIPT, reversed: true });
    await shows('Nothing on this document can be reversed.');
    expect(buttons('Reverse')).toHaveLength(0);
  });

  it('offers no reversal of a document that another module made', async () => {
    await openDocument({ ...RECEIPT, madeByModule: true });
    await shows('Another module made this document for DN-1042.');
    expect(link('Reverse')).toBeUndefined();
  });

  it('refuses the reverse page without the permission', async () => {
    await open('stock-documents/d1/reverse', READ);
    await shows('You do not have permission to do this.');
  });

  it('posts a draft, or cancels it after confirmation', async () => {
    await openDocument(DRAFT);
    expect(text()).toContain('Stock does not change until it is posted.');
    await click('Cancel draft');
    await shows('Cancel this draft?');
    await click('Cancel draft');
    (await request(`${DOCUMENTS}/d1/cancel`)).flush(
      { code: 'CONFLICT', detail: 'This document is already posted.' },
      { status: 409, statusText: 'Conflict' },
    );
    await shows('This document is already posted.');
    await click('Post');
    (await request(`${DOCUMENTS}/d1/post`)).flush(RECEIPT);
    await vi.waitFor(() => expect(link('Reverse')).toBeDefined());
  });

  it('checks stock totals, and repairs one with a reason', async () => {
    await open('stock-check');
    (await request(CHECK)).flush(WRONG);
    await shows('2 of 148 stock totals do not match their movements');
    expect(text()).toContain('Only the 1 largest differences are listed.');
    expect(text()).toContain('-3 PCS');
    await stable();

    await click('Repair HAM-01 in MAIN');
    await shows('HAM-01 in MAIN changes from 17 PCS to 20 PCS');
    type('app-reason-dialog textarea', 'x'.repeat(301));
    await click('Repair');
    await shows('Enter a reason of at most 300 characters.');
    type('app-reason-dialog textarea', ' Restored backup ');
    await click('Repair');
    const refused = await request(`${CHECK}/repairs`);
    expect(refused.request.body).toEqual({
      productId: 'p1',
      warehouseId: 'w1',
      locationId: null,
      expected: 20,
      recorded: 17,
      reason: 'Restored backup',
    });
    refused.flush(
      { code: 'CONFLICT', detail: 'This stock changed since the check.' },
      { status: 409, statusText: 'Conflict' },
    );
    await shows('This stock changed since the check.');

    await click('Check again');
    (await request(CHECK)).flush(WRONG);
    await stable();
    await click('Repair HAM-01 in MAIN');
    type('app-reason-dialog textarea', 'Restored backup');
    await click('Repair');
    (await request(`${CHECK}/repairs`)).flush(null, { status: 204, statusText: 'No Content' });
    (await request(CHECK)).flush(ALL_WELL);
    await shows('All stock totals match their movements');
    expect(text()).not.toContain('HAM-01');
  });

  it('lets a user who may only read check stock, but not repair it', async () => {
    await open('stock-check', READ);
    (await request(CHECK)).flush(WRONG);
    await shows('HAM-01 · Hammer');
    expect(buttons('Repair HAM-01 in MAIN')).toHaveLength(0);
  });

  it('offers no changes to a user who may only read', async () => {
    await openDocument(RECEIPT, READ);
    expect(link('Reverse')).toBeUndefined();
    const done = harness.navigateByUrl('/apps/inventory/stock');
    await navigation();
    await done;
    (await request(WAREHOUSES)).flush(page([MAIN]));
    (await request(LEVELS)).flush(page([]));
    await shows('Nothing is in stock yet.');
    expect(link('Receive')).toBeUndefined();
  });
});
