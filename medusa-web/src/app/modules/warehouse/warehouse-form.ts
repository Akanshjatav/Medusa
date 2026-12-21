import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { Router, RouterLink } from '@angular/router';
import { ActionState } from '../../core/ui/action-state';
import { Crumb, PageHeader } from '../../core/ui/page-header';
import { Warehouse, WarehouseApi, WAREHOUSES_URL } from './warehouse-api';

/**
 * Creates a warehouse, or edits one when the address has its ID, then opens it. The rules match
 * CreateWarehouseRequest and UpdateWarehouseRequest in the backend. The code cannot be edited.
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
  selector: 'app-warehouse-form',
  templateUrl: './warehouse-form.html',
})
export class WarehouseForm {
  private readonly api = inject(WarehouseApi);
  private readonly router = inject(Router);

  /** From the address; absent for a new warehouse. */
  readonly id = input<string>();

  protected readonly editing = signal<Warehouse | undefined>(undefined);
  protected readonly state = new ActionState();
  protected readonly form = inject(NonNullableFormBuilder).group({
    code: ['', [Validators.required, Validators.pattern(/^\s*[A-Za-z0-9][A-Za-z0-9_-]{0,19}\s*$/)]],
    name: ['', [Validators.required, Validators.pattern(/\S/), Validators.maxLength(200)]],
    description: ['', [Validators.maxLength(2000)]],
  });
  protected readonly crumbs = computed<Crumb[]>(() => {
    const warehouse = this.editing();
    const list = { label: 'Warehouses', url: WAREHOUSES_URL };
    return warehouse
      ? [list, { label: warehouse.code, url: `${WAREHOUSES_URL}/${warehouse.id}` }]
      : [list];
  });
  protected readonly cancelUrl = computed(() =>
    this.id() ? `${WAREHOUSES_URL}/${this.id()}` : WAREHOUSES_URL,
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
        ? await this.api.update(id, { name, description })
        : await this.api.create({ code, name, description });
      await this.router.navigate([WAREHOUSES_URL, saved.id]);
    });
  }

  private async load(id: string): Promise<void> {
    this.form.controls.code.disable();
    await this.state.run(async () => {
      const warehouse = await this.api.get(id);
      this.editing.set(warehouse);
      this.form.setValue({
        code: warehouse.code,
        name: warehouse.name,
        description: warehouse.description ?? '',
      });
    });
  }
}
