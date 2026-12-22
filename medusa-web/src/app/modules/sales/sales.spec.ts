import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ApplicationRef } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { createAppConfig } from '../../app.config';
import { TokenStore } from '../../core/auth/token-store';

const API = 'https://api.example/api/v1';
const CUSTOMERS = '/sales/customers';
const LIST = `${CUSTOMERS}?page=0&size=20&sort=code&direction=asc`;
const SHOP_ITEM = {
  id: 'c1',
  code: 'SHOP-1',
  name: 'Corner Shop',
  email: 'owner@shop.in',
  phone: null,
  city: 'Mumbai',
  active: true,
};
const SHOP = {
  ...SHOP_ITEM,
  billingAddress: '12 Main Road, Pune',
  taxNumber: '27ABCDE1234F1Z5',
  paymentTermsDays: 30,
  notes: null,
  contacts: [
    { id: 'k1', name: 'Asha', role: 'Buyer', email: 'asha@shop.in', phone: null, primary: true },
  ],
  addresses: [
    {
      id: 'a1',
      label: 'Store',
      line1: '5 Station Road',
      line2: null,
      city: 'Mumbai',
      region: 'Maharashtra',
      postalCode: '400001',
      country: 'IN',
      defaultAddress: true,
    },
  ],
  createdAt: '2026-12-23T10:00:00Z',
  updatedAt: '2026-12-23T10:00:00Z',
  createdBy: '1',
};
const ENTRIES = [
  {
    moduleId: 'medusa-sales',
    moduleName: 'Sales',
    routeKey: 'sales.customers',
    label: 'Customers',
  },
];
const READ = 'sales.customer.read';
const MANAGE = 'sales.customer.manage';

/** Uses the registry that the real application uses, so this also checks the registration. */
describe('the customer pages', () => {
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

  async function openCustomers(items: unknown[], permissions = [READ, MANAGE]) {
    await login(permissions);
    await vi.waitFor(() => expect(link('Customers')).toBeDefined());
    link('Customers')!.click();
    await navigation();
    (await request(LIST)).flush(page(items));
    await vi.waitFor(() => expect(text()).not.toContain('Loading…'));
    await stable();
  }

  async function openShop(permissions = [READ, MANAGE]) {
    await openCustomers([SHOP_ITEM], permissions);
    link('SHOP-1')!.click();
    await navigation();
    (await request(`${CUSTOMERS}/c1`)).flush(SHOP);
    await vi.waitFor(() => expect(text()).toContain('Delivery addresses (1)'));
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

  function type(field: HTMLInputElement | HTMLTextAreaElement, value: string) {
    field.value = value;
    field.dispatchEvent(new Event('input'));
  }

  function field(name: string, index = 0) {
    return document.querySelectorAll<HTMLInputElement>(
      `app-customer-form [formcontrolname="${name}"]`,
    )[index];
  }

  function checkbox(label: string, index: number) {
    return Array.from(document.querySelectorAll<HTMLElement>('mat-checkbox'))
      .filter((box) => box.textContent.trim() === label)
      [index].querySelector('input')!;
  }

  it('lists customers and shows one with its contacts and addresses', async () => {
    await openShop();
    expect(text()).toContain('SHOP-1 · Corner Shop');
    expect(text()).toContain('30 days');
    expect(text()).toContain('Asha');
    expect(text()).toContain('Primary');
    expect(text()).toContain('5 Station Road');
    expect(text()).toContain('Mumbai 400001, Maharashtra, IN');
    expect(text()).toContain('Default');
    expect(link('Edit')).toBeDefined();
    expect(url()).toBe('/apps/sales/customers/c1');
  });

  it('hides the changes from someone who may only look', async () => {
    await openShop([READ]);
    expect(link('Edit')).toBeUndefined();
    expect(text()).not.toContain('Deactivate');
  });

  it('creates a customer with a contact and a default address', async () => {
    await openCustomers([]);
    expect(text()).toContain('Create the first one with New customer.');
    link('New customer')!.click();
    await navigation();
    const submit = await button('Create customer');
    await stable();
    type(field('code'), 'shop-1');
    type(field('name'), 'Corner Shop');
    (await button('Add contact')).click();
    await stable();
    type(field('name', 1), 'Asha');
    (await button('Add address')).click();
    await stable();
    submit.click();
    await vi.waitFor(() => expect(text()).toContain('Enter a city.'));
    http.expectNone(`${API}${CUSTOMERS}`);

    type(field('label'), 'Store');
    type(field('line1'), '5 Station Road');
    type(field('city'), 'Mumbai');
    submit.click();
    const creation = await request(CUSTOMERS);
    expect(creation.request.body).toEqual({
      code: 'shop-1',
      name: 'Corner Shop',
      email: '',
      phone: '',
      billingAddress: '',
      taxNumber: '',
      paymentTermsDays: null,
      notes: '',
      contacts: [{ id: null, name: 'Asha', role: '', email: '', phone: '', primary: false }],
      addresses: [
        {
          id: null,
          label: 'Store',
          line1: '5 Station Road',
          line2: '',
          city: 'Mumbai',
          region: '',
          postalCode: '',
          country: 'IN',
          defaultAddress: true,
        },
      ],
    });
    creation.flush(SHOP);
    await navigation();
    (await request(`${CUSTOMERS}/c1`)).flush(SHOP);
    await vi.waitFor(() => expect(url()).toBe('/apps/sales/customers/c1'));
  });

  it('edits a customer, keeps the IDs and allows one default address', async () => {
    await openShop();
    link('Edit')!.click();
    await navigation();
    (await request(`${CUSTOMERS}/c1`)).flush(SHOP);
    const submit = await button('Save changes');
    await stable();
    expect(field('code').disabled).toBe(true);
    (await button('Add address')).click();
    await stable();
    type(field('label', 1), 'Depot');
    type(field('line1', 1), '9 MIDC Road');
    type(field('city', 1), 'Nashik');
    checkbox('Default', 1).click();
    await stable();
    expect(checkbox('Default', 0).checked).toBe(false);
    (await button('Remove contact 1')).click();
    await stable();
    submit.click();
    const update = await request(`${CUSTOMERS}/c1`);
    expect(update.request.method).toBe('PUT');
    expect(update.request.body.contacts).toEqual([]);
    expect(
      update.request.body.addresses.map((a: { id: string | null; defaultAddress: boolean }) => [
        a.id,
        a.defaultAddress,
      ]),
    ).toEqual([
      ['a1', false],
      [null, true],
    ]);
    update.flush(SHOP);
    await navigation();
    (await request(`${CUSTOMERS}/c1`)).flush(SHOP);
    await vi.waitFor(() => expect(url()).toBe('/apps/sales/customers/c1'));
  });
});
