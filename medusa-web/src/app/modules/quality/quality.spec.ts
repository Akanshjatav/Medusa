import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ApplicationRef } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { createAppConfig } from '../../app.config';
import { TokenStore } from '../../core/auth/token-store';
import { choiceInput, choiceSearch, pickChoice } from '../../core/ui/choice-field.testing';

const API = 'https://api.example/api/v1';
const INSPECTIONS = '/quality/inspections';
const RECALLS = '/quality/recalls';
const MAIN = { id: 'w1', code: 'MAIN', name: 'Main warehouse', active: true };
const HAMMER = { id: 'p1', code: 'HAM', name: 'Hammer', active: true };
const PCS = { id: 'u1', code: 'PCS', name: 'Piece' };
const READ = 'quality.inspection.read';
const DECIDE = 'quality.inspection.decide';
const RULES = 'quality.rule.manage';
const RECALL = 'quality.recall.manage';
const ENTRIES = ['inspections', 'rules', 'recalls'].map((key) => ({
  moduleId: 'medusa-quality',
  moduleName: 'Quality',
  routeKey: `quality.${key}`,
  label: key,
}));
const LINE = {
  id: 'l1',
  lineNumber: 1,
  product: HAMMER,
  unit: PCS,
  quantity: 6,
  waiting: 4,
  blocked: 2,
  released: 0,
  scrapped: 0,
};
const INSPECTION = {
  id: 'i1',
  number: 'QI-00001',
  status: 'OPEN',
  source: 'sales.return',
  sourceId: 'rt1',
  sourceReference: 'RT-00001',
  sourceNote: 'Box was wet',
  warehouse: MAIN,
  createdAt: '2026-12-22T10:00:00Z',
  createdBy: '1',
  updatedAt: '2026-12-22T10:00:00Z',
  finishedAt: null,
  version: 1,
  lines: [LINE],
  decisions: [
    {
      id: 'd1',
      lineId: 'l1',
      from: 'WAITING',
      action: 'BLOCK',
      quantity: 2,
      note: 'Cracked',
      stockDocumentId: null,
      decidedAt: '2026-12-22T10:30:00Z',
      decidedBy: '1',
    },
  ],
};
const RECALL_ONE = {
  id: 'rc1',
  number: 'RC-00001',
  status: 'OPEN',
  product: HAMMER,
  unit: PCS,
  dispatchedFrom: '2026-12-01',
  dispatchedTo: '2026-12-20',
  reason: 'Supplier warning',
  createdAt: '2026-12-22T10:00:00Z',
  createdBy: '1',
  closedAt: null,
  closedBy: null,
  resolution: null,
  closingNote: null,
  version: 0,
  stock: [{ warehouse: MAIN, blocked: 25, released: 0, scrapped: 0, stockDocumentId: null }],
  salesActive: true,
  dispatches: [
    {
      dispatchId: 'dn1',
      dispatchNumber: 'DN-00003',
      postingDate: '2026-12-10',
      salesOrderId: 'so1',
      salesOrderNumber: 'SO-00007',
      customerId: 'c1',
      customerCode: 'BOB',
      customerName: 'Bob Builders',
      quantity: 4,
    },
  ],
};

/** Uses the registry that the real application uses, so this also checks the registration. */
describe('the quality module', () => {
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

  async function openInspection(permissions: string[]) {
    await login(permissions);
    await go('/apps/quality/inspections/i1');
    (await request(`${INSPECTIONS}/i1`)).flush(INSPECTION);
    await vi.waitFor(() => expect(text()).toContain('Products (1)'));
    await stable();
  }

  it('lists inspections with what waits and what is blocked', async () => {
    await login([READ]);
    await go('/apps/quality/inspections');
    (await request(`${INSPECTIONS}?page=0&size=20&sort=createdAt&direction=desc`)).flush(
      page([
        {
          id: 'i1',
          number: 'QI-00001',
          status: 'BLOCKED',
          source: 'procurement.goods-receipt',
          sourceReference: 'GR-00004',
          warehouse: MAIN,
          lineCount: 1,
          waiting: 0,
          blocked: 3,
          createdAt: '2026-12-22T10:00:00Z',
          updatedAt: '2026-12-22T10:00:00Z',
        },
      ]),
    );
    await vi.waitFor(() => expect(text()).toContain('QI-00001'));
    expect(text()).toContain('Goods receipt GR-00004');
    expect(text()).toContain('Blocked');
    expect(text()).toContain('1 inspection');
  });

  it('saves several decisions at once, with one key kept while retrying', async () => {
    await openInspection([READ, DECIDE]);
    expect(text()).toContain('Customer return');
    expect(text()).toContain('Box was wet');
    expect(text()).toContain('Cracked');
    type(document.querySelector('[aria-label="Release waiting of line 1"]')!, '3');
    type(document.querySelector('[aria-label="Scrap blocked of line 1"]')!, '2');
    (await button('Save decisions')).click();
    await vi.waitFor(() => expect(text()).toContain('Say why goods are blocked or scrapped.'));
    type(document.querySelector('textarea')!, ' Broken handles ');
    (await button('Save decisions')).click();
    const lost = await request(`${INSPECTIONS}/i1/decisions`);
    expect(lost.request.body).toEqual({
      lines: [
        { lineId: 'l1', from: 'WAITING', action: 'RELEASE', quantity: 3 },
        { lineId: 'l1', from: 'BLOCKED', action: 'SCRAP', quantity: 2 },
      ],
      note: 'Broken handles',
    });
    const key = lost.request.headers.get('Idempotency-Key');
    expect(key).toMatch(/^[0-9a-f]{32}$/);
    lost.error(new ProgressEvent('error'), { status: 0, statusText: 'Unknown Error' });
    (await button('Save decisions')).click();
    const again = await request(`${INSPECTIONS}/i1/decisions`);
    expect(again.request.headers.get('Idempotency-Key')).toBe(key);
    again.flush({
      ...INSPECTION,
      lines: [{ ...LINE, waiting: 1, blocked: 0, released: 3, scrapped: 2 }],
    });
    await vi.waitFor(() => expect(text()).toContain('Saved 2 decisions.'));
  });

  it('refuses more than is waiting, and hides deciding from readers', async () => {
    await openInspection([READ, DECIDE]);
    type(document.querySelector('[aria-label="Release waiting of line 1"]')!, '3');
    type(document.querySelector('[aria-label="Block waiting of line 1"]')!, '2');
    (await button('Save decisions')).click();
    await vi.waitFor(() => expect(text()).toContain('Line 1 has only 4 PCS waiting.'));
  });

  it('shows no decision form without the permission to decide', async () => {
    await openInspection([READ]);
    expect(text()).not.toContain('Save decisions');
    expect(text()).toContain('Decisions (1)');
  });

  it('stops inspecting a product on receipt', async () => {
    await login([READ, RULES]);
    await go('/apps/quality/rules');
    const rule = {
      product: HAMMER,
      inspectOnReceipt: true,
      note: 'Check the handles',
      updatedAt: '2026-12-22T10:00:00Z',
      updatedBy: '1',
    };
    (await request('/quality/product-rules?page=0&size=20')).flush(page([rule]));
    await vi.waitFor(() => expect(text()).toContain('Check the handles'));
    (await button('Stop inspecting')).click();
    const box = await dialog();
    (await button('Stop inspecting', box)).click();
    const change = await request('/quality/product-rules/p1');
    expect(change.request.method).toBe('PUT');
    expect(change.request.body).toEqual({ inspectOnReceipt: false, note: null });
    change.flush({ ...rule, inspectOnReceipt: false });
    (await request('/quality/product-rules?page=0&size=20')).flush(page([]));
    await vi.waitFor(() => expect(text()).toContain('No product is inspected on receipt.'));
  });

  it('blocks stock in the warehouses chosen one by one for a new recall', async () => {
    const south = { id: 'w2', code: 'SOUTH', name: 'South depot', active: true };
    await login([READ, RECALL]);
    await go('/apps/quality/recalls/new');
    (await request(choiceSearch('/warehouse/warehouses'))).flush(page([MAIN, south]));
    const label = 'Add a warehouse to block stock in';
    await pickChoice(
      picker,
      label,
      '/warehouse/warehouses',
      [MAIN, south],
      'MAIN · Main warehouse',
    );
    await vi.waitFor(() => expect(choiceInput(label).value).toBe(''));
    // The same search shows again without asking the server.
    const input = choiceInput(label);
    input.dispatchEvent(new Event('focus'));
    input.dispatchEvent(new Event('focusin'));
    await stable();
    const option = await vi.waitFor(() => {
      const found = Array.from(document.querySelectorAll<HTMLElement>('mat-option')).find(
        (candidate) => candidate.textContent.trim() === 'SOUTH · South depot',
      );
      expect(found).toBeDefined();
      return found!;
    });
    option.click();
    await stable();
    input.dispatchEvent(new Event('blur'));
    const chosen = () =>
      Array.from(document.querySelectorAll('.chosen li'), (item) =>
        item.textContent.replace(/\s+/g, ' ').trim(),
      );
    await vi.waitFor(() =>
      expect(chosen()).toEqual(['MAIN · Main warehouse', 'SOUTH · South depot']),
    );

    (await button('Remove MAIN')).click();
    await stable();
    expect(chosen()).toEqual(['SOUTH · South depot']);
    (await button('Remove SOUTH')).click();
    (await button('Open recall')).click();
    await vi.waitFor(() => expect(text()).toContain('Choose at least one warehouse.'));
    http.expectNone(`${API}${RECALLS}`);
  });

  it('shows who received a recalled product, and scraps its stock with a reason', async () => {
    await login([READ, RECALL]);
    await go('/apps/quality/recalls/rc1');
    (await request(`${RECALLS}/rc1`)).flush(RECALL_ONE);
    await vi.waitFor(() => expect(text()).toContain('Customers who received it (1)'));
    expect(text()).toContain('BOB · Bob Builders');
    expect(text()).toContain('SO-00007');
    await stable();
    (await button('Scrap stock')).click();
    const box = await dialog();
    await stable();
    (await button('Scrap stock', box)).click();
    await stable();
    expect(http.match(`${API}${RECALLS}/rc1/close`)).toHaveLength(0);
    type(box.querySelector('textarea')!, 'Unsafe');
    (await button('Scrap stock', box)).click();
    const close = await request(`${RECALLS}/rc1/close`);
    expect(close.request.body).toEqual({ resolution: 'SCRAP', note: 'Unsafe' });
    close.flush({
      ...RECALL_ONE,
      status: 'CLOSED',
      resolution: 'SCRAP',
      closingNote: 'Unsafe',
      closedAt: '2026-12-23T10:00:00Z',
      closedBy: '1',
    });
    await vi.waitFor(() => expect(text()).toContain('stock scrapped'));
    expect(text()).not.toContain('Release stock');
  });
});
