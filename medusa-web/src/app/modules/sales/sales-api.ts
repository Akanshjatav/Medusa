import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { APP_CONFIG } from '../../core/config/app-config';
import { Direction } from '../../core/ui/list-query';

export const READ_CUSTOMERS = 'sales.customer.read';
export const MANAGE_CUSTOMERS = 'sales.customer.manage';

/** Where the pages live, as registered in the manifest. */
export const CUSTOMERS_URL = '/apps/sales/customers';

/** The backend's limits of contacts and addresses per customer. */
export const MAX_CONTACTS = 20;
export const MAX_ADDRESSES = 20;

export interface Page<T> {
  readonly items: readonly T[];
  readonly page: number;
  readonly size: number;
  readonly totalItems: number;
}

export interface CustomerListItem {
  readonly id: string;
  readonly code: string;
  readonly name: string;
  readonly email: string | null;
  readonly phone: string | null;
  /** Of the default delivery address. */
  readonly city: string | null;
  readonly active: boolean;
}

export interface Contact {
  readonly id: string;
  readonly name: string;
  readonly role: string | null;
  readonly email: string | null;
  readonly phone: string | null;
  readonly primary: boolean;
}

export interface Address {
  readonly id: string;
  readonly label: string;
  readonly line1: string;
  readonly line2: string | null;
  readonly city: string;
  readonly region: string | null;
  readonly postalCode: string | null;
  /** Two letters, such as IN. */
  readonly country: string;
  readonly defaultAddress: boolean;
}

export interface Customer {
  readonly id: string;
  readonly code: string;
  readonly name: string;
  readonly email: string | null;
  readonly phone: string | null;
  readonly billingAddress: string | null;
  readonly taxNumber: string | null;
  /** Days the customer has to pay an invoice. */
  readonly paymentTermsDays: number | null;
  readonly notes: string | null;
  readonly active: boolean;
  readonly contacts: readonly Contact[];
  readonly addresses: readonly Address[];
  readonly createdAt: string;
  readonly updatedAt: string;
  readonly createdBy: string;
}

/** A contact or address to save: with the ID of one to keep, or a null ID for a new one. */
export type Changed<T extends { id: string }> = Omit<T, 'id'> & { readonly id: string | null };

/** Everything but the code. Contacts and addresses are the whole new lists. */
export interface CustomerChanges {
  readonly name: string;
  readonly email: string;
  readonly phone: string;
  readonly billingAddress: string;
  readonly taxNumber: string;
  readonly paymentTermsDays: number | null;
  readonly notes: string;
  readonly contacts: readonly Changed<Contact>[];
  readonly addresses: readonly Changed<Address>[];
}

export interface NewCustomer extends CustomerChanges {
  readonly code: string;
}

export const CUSTOMER_SORTS = ['code', 'name', 'active', 'createdAt'] as const;
export type CustomerSort = (typeof CUSTOMER_SORTS)[number];

export const CUSTOMER_STATUSES = ['active', 'inactive'] as const;
export type CustomerStatus = (typeof CUSTOMER_STATUSES)[number];

export interface CustomerQuery {
  readonly page: number;
  readonly size: number;
  readonly search: string;
  readonly sort: CustomerSort;
  readonly direction: Direction;
  /** Undefined for all customers. */
  readonly status: CustomerStatus | undefined;
}

/** One address on one or more lines, as people write it. */
export function addressLines(address: Address): string[] {
  const place = [address.postalCode ? `${address.city} ${address.postalCode}` : address.city];
  if (address.region) {
    place.push(address.region);
  }
  place.push(address.country);
  return [address.line1, ...(address.line2 ? [address.line2] : []), place.join(', ')];
}

/** The customers of the logged-in user's organization. */
@Injectable({ providedIn: 'root' })
export class SalesApi {
  private readonly http = inject(HttpClient);
  private readonly url = `${inject(APP_CONFIG).apiBaseUrl}/api/v1/sales`;

  customers({ status, search, ...query }: CustomerQuery): Promise<Page<CustomerListItem>> {
    const params = {
      ...query,
      ...(search ? { search } : {}),
      ...(status ? { active: status === 'active' } : {}),
    };
    return firstValueFrom(
      this.http.get<Page<CustomerListItem>>(`${this.url}/customers`, { params }),
    );
  }

  customer(id: string): Promise<Customer> {
    return firstValueFrom(this.http.get<Customer>(this.at(id)));
  }

  createCustomer(customer: NewCustomer): Promise<Customer> {
    return firstValueFrom(this.http.post<Customer>(`${this.url}/customers`, customer));
  }

  updateCustomer(id: string, changes: CustomerChanges): Promise<Customer> {
    return firstValueFrom(this.http.put<Customer>(this.at(id), changes));
  }

  change(id: string, operation: 'activate' | 'deactivate'): Promise<Customer> {
    return firstValueFrom(this.http.post<Customer>(`${this.at(id)}/${operation}`, null));
  }

  private at(id: string): string {
    return `${this.url}/customers/${encodeURIComponent(id)}`;
  }
}
