import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import {
  FormGroup,
  NonNullableFormBuilder,
  ReactiveFormsModule,
  ValidatorFn,
  Validators,
} from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { Router, RouterLink } from '@angular/router';
import { ActionState } from '../../core/ui/action-state';
import { Icon } from '../../core/ui/icon';
import { Crumb, PageHeader } from '../../core/ui/page-header';
import {
  Address,
  Contact,
  Customer,
  CUSTOMERS_URL,
  MAX_ADDRESSES,
  MAX_CONTACTS,
  SalesApi,
} from './sales-api';

const text = (max: number): ValidatorFn[] => [Validators.maxLength(max)];
const required = (max: number): ValidatorFn[] => [
  Validators.required,
  Validators.pattern(/\S/),
  Validators.maxLength(max),
];

/**
 * Creates a customer, or edits one when the address has its ID, then opens it. The rules match
 * CreateCustomerRequest and UpdateCustomerRequest in the backend. The code cannot be edited.
 * Contacts and delivery addresses are saved with the customer, as whole lists.
 */
@Component({
  imports: [
    Icon,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatInputModule,
    PageHeader,
    ReactiveFormsModule,
    RouterLink,
  ],
  selector: 'app-customer-form',
  styles: `
    .form-page {
      max-width: 64rem;
    }
    .pair {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(14rem, 1fr));
      gap: 0 1rem;
    }
    fieldset {
      display: flex;
      flex-direction: column;
      align-items: flex-start;
      gap: 0.5rem;
      margin: 0.5rem 0 0;
      padding: 0;
      border: 0;
    }
    legend {
      padding: 0 0 0.25rem;
      font-weight: 600;
    }
    .entry {
      display: flex;
      flex-wrap: wrap;
      align-items: flex-start;
      gap: 0.5rem;
      width: 100%;
    }
    .entry.card {
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: 0.5rem;
      padding: 0.75rem 0.75rem 0;
      box-sizing: border-box;
    }
    .entry mat-form-field {
      flex: 1 1 9rem;
      min-width: 0;
    }
    .entry .wide-field {
      flex: 2 1 16rem;
    }
    .entry .narrow-field {
      flex: 0 1 6rem;
    }
    .entry mat-checkbox,
    .entry button {
      margin-top: 0.5rem;
    }
  `,
  templateUrl: './customer-form.html',
})
export class CustomerForm {
  private readonly api = inject(SalesApi);
  private readonly router = inject(Router);
  private readonly builder = inject(NonNullableFormBuilder);

  /** From the address; absent for a new customer. */
  readonly id = input<string>();

  protected readonly maxContacts = MAX_CONTACTS;
  protected readonly maxAddresses = MAX_ADDRESSES;
  protected readonly editing = signal<Customer | undefined>(undefined);
  protected readonly state = new ActionState();
  protected readonly form = this.builder.group({
    code: ['', [Validators.required, Validators.pattern(/^\s*[A-Za-z0-9][A-Za-z0-9_-]{0,19}\s*$/)]],
    name: ['', required(200)],
    email: ['', [Validators.email, Validators.maxLength(254)]],
    phone: ['', text(50)],
    billingAddress: ['', text(1000)],
    taxNumber: ['', text(50)],
    paymentTermsDays: ['', [Validators.pattern(/^\s*\d{1,3}\s*$/), Validators.max(365)]],
    notes: ['', text(2000)],
    contacts: this.builder.array<ReturnType<CustomerForm['contactGroup']>>([]),
    addresses: this.builder.array<ReturnType<CustomerForm['addressGroup']>>([]),
  });
  protected readonly crumbs = computed<Crumb[]>(() => {
    const customer = this.editing();
    const list = { label: 'Customers', url: CUSTOMERS_URL };
    return customer
      ? [list, { label: customer.code, url: `${CUSTOMERS_URL}/${customer.id}` }]
      : [list];
  });
  protected readonly cancelUrl = computed(() =>
    this.id() ? `${CUSTOMERS_URL}/${this.id()}` : CUSTOMERS_URL,
  );

  constructor() {
    effect(() => {
      const id = this.id();
      if (id) {
        untracked(() => void this.load(id));
      }
    });
  }

  protected get contacts() {
    return this.form.controls.contacts;
  }

  protected get addresses() {
    return this.form.controls.addresses;
  }

  protected addContact(): void {
    this.contacts.push(this.contactGroup());
  }

  /** The first address becomes the default. */
  protected addAddress(): void {
    this.addresses.push(this.addressGroup(undefined, this.addresses.length === 0));
  }

  /** Only one can be ticked: ticking one unticks the others. */
  protected only(groups: FormGroup[], key: 'primary' | 'defaultAddress', chosen: number): void {
    if (groups[chosen].get(key)!.value) {
      groups.forEach((group, index) => {
        if (index !== chosen) {
          group.get(key)!.setValue(false);
        }
      });
    }
  }

  protected async submit(): Promise<void> {
    if (this.form.invalid || this.state.busy()) {
      this.form.markAllAsTouched();
      return;
    }
    const { code, paymentTermsDays, contacts, addresses, ...rest } = this.form.getRawValue();
    const changes = {
      ...rest,
      paymentTermsDays: paymentTermsDays.trim() ? Number(paymentTermsDays) : null,
      contacts: contacts.map((contact) => ({ ...contact, id: contact.id || null })),
      addresses: addresses.map((address) => ({ ...address, id: address.id || null })),
    };
    const id = this.id();
    await this.state.run(async () => {
      const saved = id
        ? await this.api.updateCustomer(id, changes)
        : await this.api.createCustomer({ code, ...changes });
      await this.router.navigate([CUSTOMERS_URL, saved.id]);
    });
  }

  private contactGroup(contact?: Contact) {
    return this.builder.group({
      id: [contact?.id ?? ''],
      name: [contact?.name ?? '', required(200)],
      role: [contact?.role ?? '', text(100)],
      email: [contact?.email ?? '', [Validators.email, Validators.maxLength(254)]],
      phone: [contact?.phone ?? '', text(50)],
      primary: [contact?.primary ?? false],
    });
  }

  private addressGroup(address?: Address, defaultAddress = false) {
    return this.builder.group({
      id: [address?.id ?? ''],
      label: [address?.label ?? '', required(100)],
      line1: [address?.line1 ?? '', required(200)],
      line2: [address?.line2 ?? '', text(200)],
      city: [address?.city ?? '', required(100)],
      region: [address?.region ?? '', text(100)],
      postalCode: [address?.postalCode ?? '', text(20)],
      country: [
        address?.country ?? 'IN',
        [Validators.required, Validators.pattern(/^\s*[A-Za-z]{2}\s*$/)],
      ],
      defaultAddress: [address?.defaultAddress ?? defaultAddress],
    });
  }

  private async load(id: string): Promise<void> {
    this.form.controls.code.disable();
    await this.state.run(async () => {
      const customer = await this.api.customer(id);
      this.editing.set(customer);
      this.contacts.clear();
      customer.contacts.forEach((contact) => this.contacts.push(this.contactGroup(contact)));
      this.addresses.clear();
      customer.addresses.forEach((address) => this.addresses.push(this.addressGroup(address)));
      this.form.patchValue({
        code: customer.code,
        name: customer.name,
        email: customer.email ?? '',
        phone: customer.phone ?? '',
        billingAddress: customer.billingAddress ?? '',
        taxNumber: customer.taxNumber ?? '',
        paymentTermsDays:
          customer.paymentTermsDays === null ? '' : String(customer.paymentTermsDays),
        notes: customer.notes ?? '',
      });
    });
  }
}
