import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { Router, RouterLink } from '@angular/router';
import { ActionState } from '../../core/ui/action-state';
import { Crumb, PageHeader } from '../../core/ui/page-header';
import { Supplier, SupplierApi, SupplierCategory, SUPPLIERS_URL } from './supplier-api';

/**
 * Creates a supplier, or edits one when the address has its ID, then opens it. The rules match
 * CreateSupplierRequest and UpdateSupplierRequest in the backend. The code cannot be edited.
 */
@Component({
  imports: [
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    PageHeader,
    ReactiveFormsModule,
    RouterLink,
  ],
  selector: 'app-supplier-form',
  templateUrl: './supplier-form.html',
})
export class SupplierForm {
  private readonly api = inject(SupplierApi);
  private readonly router = inject(Router);

  /** From the address; absent for a new supplier. */
  readonly id = input<string>();

  protected readonly editing = signal<Supplier | undefined>(undefined);
  protected readonly categories = signal<readonly SupplierCategory[]>([]);
  protected readonly state = new ActionState();
  protected readonly form = inject(NonNullableFormBuilder).group({
    code: ['', [Validators.required, Validators.pattern(/^\s*[A-Za-z0-9][A-Za-z0-9_-]{0,19}\s*$/)]],
    name: ['', [Validators.required, Validators.pattern(/\S/), Validators.maxLength(200)]],
    categoryId: [''],
    contactName: ['', [Validators.maxLength(200)]],
    email: ['', [Validators.email, Validators.maxLength(254)]],
    phone: ['', [Validators.maxLength(50)]],
    address: ['', [Validators.maxLength(1000)]],
    taxNumber: ['', [Validators.maxLength(50)]],
    paymentTermsDays: ['', [Validators.pattern(/^\s*\d{1,3}\s*$/), Validators.max(365)]],
    notes: ['', [Validators.maxLength(2000)]],
  });
  protected readonly crumbs = computed<Crumb[]>(() => {
    const supplier = this.editing();
    const list = { label: 'Suppliers', url: SUPPLIERS_URL };
    return supplier
      ? [list, { label: supplier.code, url: `${SUPPLIERS_URL}/${supplier.id}` }]
      : [list];
  });
  protected readonly cancelUrl = computed(() =>
    this.id() ? `${SUPPLIERS_URL}/${this.id()}` : SUPPLIERS_URL,
  );

  constructor() {
    effect(() => {
      const id = this.id();
      if (id) {
        untracked(() => void this.load(id));
      }
    });
    void this.loadCategories();
  }

  protected async submit(): Promise<void> {
    if (this.form.invalid || this.state.busy()) {
      this.form.markAllAsTouched();
      return;
    }
    const { code, categoryId, paymentTermsDays, ...rest } = this.form.getRawValue();
    const changes = {
      ...rest,
      categoryId: categoryId || null,
      paymentTermsDays: paymentTermsDays.trim() ? Number(paymentTermsDays) : null,
    };
    const id = this.id();
    await this.state.run(async () => {
      const saved = id
        ? await this.api.updateSupplier(id, changes)
        : await this.api.createSupplier({ code, ...changes });
      await this.router.navigate([SUPPLIERS_URL, saved.id]);
    });
  }

  private async load(id: string): Promise<void> {
    this.form.controls.code.disable();
    await this.state.run(async () => {
      const supplier = await this.api.supplier(id);
      this.editing.set(supplier);
      this.form.setValue({
        code: supplier.code,
        name: supplier.name,
        categoryId: supplier.category?.id ?? '',
        contactName: supplier.contactName ?? '',
        email: supplier.email ?? '',
        phone: supplier.phone ?? '',
        address: supplier.address ?? '',
        taxNumber: supplier.taxNumber ?? '',
        paymentTermsDays:
          supplier.paymentTermsDays === null ? '' : String(supplier.paymentTermsDays),
        notes: supplier.notes ?? '',
      });
    });
  }

  private async loadCategories(): Promise<void> {
    try {
      this.categories.set(await this.api.categoryOptions());
    } catch {
      // The form still works without a category.
    }
  }
}
