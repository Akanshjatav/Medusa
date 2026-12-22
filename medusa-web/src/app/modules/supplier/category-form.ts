import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { Router, RouterLink } from '@angular/router';
import { ActionState } from '../../core/ui/action-state';
import { Crumb, PageHeader } from '../../core/ui/page-header';
import { SupplierCategory, SUPPLIER_CATEGORIES_URL, SupplierApi } from './supplier-api';

/**
 * Creates a category, or edits one when the address has its ID, then opens it. The rules match
 * CreateCategoryRequest and UpdateCategoryRequest in the backend. The code cannot be edited.
 */
@Component({
  imports: [
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    PageHeader,
    ReactiveFormsModule,
    RouterLink,
  ],
  selector: 'app-supplier-category-form',
  templateUrl: './category-form.html',
})
export class SupplierCategoryForm {
  private readonly api = inject(SupplierApi);
  private readonly router = inject(Router);

  /** From the address; absent for a new category. */
  readonly id = input<string>();

  protected readonly editing = signal<SupplierCategory | undefined>(undefined);
  protected readonly state = new ActionState();
  protected readonly form = inject(NonNullableFormBuilder).group({
    code: ['', [Validators.required, Validators.pattern(/^\s*[A-Za-z0-9][A-Za-z0-9_-]{0,19}\s*$/)]],
    name: ['', [Validators.required, Validators.pattern(/\S/), Validators.maxLength(200)]],
    description: ['', [Validators.maxLength(2000)]],
  });
  protected readonly crumbs = computed<Crumb[]>(() => {
    const category = this.editing();
    const list = { label: 'Supplier categories', url: SUPPLIER_CATEGORIES_URL };
    return category
      ? [list, { label: category.code, url: `${SUPPLIER_CATEGORIES_URL}/${category.id}` }]
      : [list];
  });
  protected readonly cancelUrl = computed(() =>
    this.id() ? `${SUPPLIER_CATEGORIES_URL}/${this.id()}` : SUPPLIER_CATEGORIES_URL,
  );

  constructor() {
    effect(() => {
      const id = this.id();
      if (id) {
        untracked(() => void this.load(id));
      }
    });
  }

  protected async submit(): Promise<void> {
    if (this.form.invalid || this.state.busy()) {
      this.form.markAllAsTouched();
      return;
    }
    const { code, name, description } = this.form.getRawValue();
    const id = this.id();
    await this.state.run(async () => {
      const saved = id
        ? await this.api.updateCategory(id, { name, description })
        : await this.api.createCategory({ code, name, description });
      await this.router.navigate([SUPPLIER_CATEGORIES_URL, saved.id]);
    });
  }

  private async load(id: string): Promise<void> {
    this.form.controls.code.disable();
    await this.state.run(async () => {
      const category = await this.api.category(id);
      this.editing.set(category);
      this.form.setValue({
        code: category.code,
        name: category.name,
        description: category.description ?? '',
      });
    });
  }
}
