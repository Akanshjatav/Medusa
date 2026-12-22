import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ApplicationRef, Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { createAppConfig } from '../../app.config';
import { AuthService } from '../../core/auth/auth.service';
import { TokenStore } from '../../core/auth/token-store';
import { NavigationService } from '../../core/modules/navigation.service';
import { RecordPanels } from '../../core/modules/record-panels';

const API = 'https://api.example/api/v1';
const SUPPLIERS = '/supplier/suppliers';
const CATEGORY_OPTIONS = '/supplier/categories?page=0&size=100&sort=code&direction=asc';
const TOOLS = { id: 'c1', code: 'TOOLS', name: 'Tools' };
const ACME_ITEM = {
  id: 's1',
  code: 'ACME',
  name: 'Acme Tools',
  category: TOOLS,
  contactName: 'Ravi',
  email: 'sales@acme.example',
  phone: null,
  active: true,
};
const ACME = {
  ...ACME_ITEM,
  address: '12 Mill Road',
  taxNumber: null,
  paymentTermsDays: 30,
  notes: null,
  productCount: 1,
  createdAt: '2026-12-22T10:00:00Z',
  updatedAt: '2026-12-22T10:00:00Z',
  createdBy: '1',
};
const HAMMER_ROW = {
  supplier: { id: 's1', code: 'ACME', name: 'Acme Tools', active: true },
  product: { id: 'p1', code: 'HAM', name: 'Hammer', active: true },
  supplierProductCode: 'AC-778',
  leadTimeDays: 3,
  purchaseUnit: { id: 'u2', code: 'BOX', name: 'Box' },
  note: null,
  updatedAt: '2026-12-22T10:00:00Z',
};
const ENTRIES = [
  {
    moduleId: 'medusa-supplier',
    moduleName: 'Suppliers',
    routeKey: 'supplier.suppliers',
    label: 'Suppliers',
  },
  {
    moduleId: 'medusa-supplier',
    moduleName: 'Suppliers',
    routeKey: 'supplier.categories',
    label: 'Supplier categories',
  },
];
const READ = 'supplier.supplier.read';
const MANAGE = 'supplier.supplier.manage';

/** Uses the registry that the real application uses, so this also checks the registration. */
describe('the supplier module', () => {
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

  async function openSuppliers(items: unknown[], permissions = [READ, MANAGE]) {
    await login(permissions);
    await vi.waitFor(() => expect(link('Suppliers')).toBeDefined());
    link('Suppliers')!.click();
    await navigation();
    (await request(CATEGORY_OPTIONS)).flush(page([TOOLS]));
    (await request(`${SUPPLIERS}?page=0&size=20&sort=code&direction=asc`)).flush(page(items));
    await vi.waitFor(() => expect(text()).not.toContain('Loading…'));
    await stable();
  }

  async function openAcme(permissions = [READ, MANAGE]) {
    await openSuppliers([ACME_ITEM], permissions);
    link('ACME')!.click();
    await navigation();
    (await request(`${SUPPLIERS}/s1`)).flush(ACME);
    (await request(`${SUPPLIERS}/s1/products`)).flush([HAMMER_ROW]);
    await vi.waitFor(() => expect(text()).toContain('Products sold (1)'));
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

  function type(selector: string, value: string) {
    const field = document.querySelector<HTMLInputElement | HTMLTextAreaElement>(selector)!;
    field.value = value;
    field.dispatchEvent(new Event('input'));
  }

  it('lists suppliers and shows one with the products it sells', async () => {
    await openAcme();
    expect(text()).toContain('ACME · Acme Tools');
    expect(text()).toContain('TOOLS · Tools');
    expect(text()).toContain('30 days');
    expect(text()).toContain('HAM · Hammer');
    expect(text()).toContain('AC-778');
    expect(text()).toContain('3 days');
    expect(text()).toContain('BOX');
    expect(text()).toContain('Add product');
    expect(url()).toBe('/apps/supplier/suppliers/s1');
  });

  it('hides the changes from someone who may only look', async () => {
    await openAcme([READ]);
    expect(text()).not.toContain('Add product');
    expect(text()).not.toContain('Remove');
    expect(link('Edit')).toBeUndefined();
    expect(link('New supplier')).toBeUndefined();
  });

  it('creates a supplier and sends only what was filled in', async () => {
    await openSuppliers([]);
    expect(text()).toContain('Create the first one with New supplier.');
    link('New supplier')!.click();
    await navigation();
    (await request(CATEGORY_OPTIONS)).flush(page([TOOLS]));
    const submit = await button('Create supplier');
    await stable();
    type('app-supplier-form [formcontrolname="code"]', 'acme');
    type('app-supplier-form [formcontrolname="name"]', 'Acme Tools');
    type('app-supplier-form [formcontrolname="email"]', 'not mail');
    submit.click();
    await vi.waitFor(() => expect(text()).toContain('Enter an email address'));
    http.expectNone(`${API}${SUPPLIERS}`);

    type('app-supplier-form [formcontrolname="email"]', 'sales@acme.example');
    type('app-supplier-form [formcontrolname="paymentTermsDays"]', '30');
    submit.click();
    const creation = await request(SUPPLIERS);
    expect(creation.request.body).toEqual({
      code: 'acme',
      name: 'Acme Tools',
      categoryId: null,
      contactName: '',
      email: 'sales@acme.example',
      phone: '',
      address: '',
      taxNumber: '',
      paymentTermsDays: 30,
      notes: '',
    });
    creation.flush(ACME);
    await navigation();
    (await request(`${SUPPLIERS}/s1`)).flush(ACME);
    (await request(`${SUPPLIERS}/s1/products`)).flush([]);
    await vi.waitFor(() => expect(text()).toContain('No products yet.'));
    expect(url()).toBe('/apps/supplier/suppliers/s1');
  });

  it('adds a product the supplier sells', async () => {
    await openAcme();
    (await button('Add product')).click();
    await stable();
    const product = document.querySelector<HTMLInputElement>('app-supplied-product-dialog input')!;
    product.focus();
    product.dispatchEvent(new Event('focusin'));
    (
      await request(
        '/inventory/products?page=0&size=20&sort=code&direction=asc&active=true&search=',
      )
    ).flush(page([{ id: 'p2', code: 'SAW', name: 'Saw' }]));
    await stable();
    const option = await vi.waitFor(() => {
      const match = Array.from(document.querySelectorAll<HTMLElement>('mat-option')).find(
        (o) => o.textContent.trim() === 'SAW · Saw',
      );
      expect(match, 'option SAW').toBeDefined();
      return match!;
    });
    option.click();
    (await request('/inventory/products/p2')).flush({
      baseUnit: { id: 'u1', code: 'PCS', name: 'Piece' },
      units: [],
    });
    await vi.waitFor(() => expect(text()).toContain('Base unit (PCS)'));
    const inputs = document.querySelectorAll<HTMLInputElement>('app-supplied-product-dialog input');
    inputs[2].value = '7';
    inputs[2].dispatchEvent(new Event('input'));
    (await button('Save')).click();
    const save = await request(`${SUPPLIERS}/s1/products/p2`);
    expect(save.request.method).toBe('PUT');
    expect(save.request.body).toEqual({
      supplierProductCode: '',
      leadTimeDays: 7,
      purchaseUnitId: null,
      note: '',
    });
    const sawRow = {
      ...HAMMER_ROW,
      product: { id: 'p2', code: 'SAW', name: 'Saw', active: true },
      leadTimeDays: 7,
      purchaseUnit: null,
      supplierProductCode: null,
    };
    save.flush(sawRow);
    (await request(`${SUPPLIERS}/s1`)).flush({ ...ACME, productCount: 2 });
    (await request(`${SUPPLIERS}/s1/products`)).flush([HAMMER_ROW, sawRow]);
    await vi.waitFor(() => expect(text()).toContain('Products sold (2)'));
    expect(text()).toContain('SAW · Saw');
  });
});

@Component({
  imports: [RecordPanels],
  template: `<app-record-panels slot="inventory.product" recordId="p1" />`,
})
class ProductPage {}

describe('the suppliers section on a product page', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        ...createAppConfig({ apiBaseUrl: 'https://api.example', instanceName: 'Acme' }).providers,
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    vi.spyOn(TestBed.inject(AuthService), 'user').mockReturnValue({ id: '1' } as never);
  });

  afterEach(() => http.verify());

  async function show(entries: unknown[]) {
    const fixture = TestBed.createComponent(ProductPage);
    const refresh = TestBed.inject(NavigationService).refresh();
    http.expectOne(`${API}/platform/navigation`).flush(entries);
    await refresh;
    fixture.detectChanges();
    await fixture.whenStable();
    return fixture;
  }

  it('lists the suppliers while the module is on and the user may see them', async () => {
    const fixture = await show(ENTRIES);
    await vi.waitFor(() =>
      http.expectOne(`${API}/supplier/product-suppliers?productId=p1`).flush([HAMMER_ROW]),
    );
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(fixture.nativeElement.textContent).toContain('Suppliers (1)');
    });
    expect(fixture.nativeElement.textContent).toContain('ACME · Acme Tools');
  });

  it('shows nothing otherwise', async () => {
    const fixture = await show([]);
    http.expectNone(`${API}/supplier/product-suppliers?productId=p1`);
    expect(fixture.nativeElement.textContent.trim()).toBe('');
  });
});
