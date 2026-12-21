import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { Router, RouterLink } from '@angular/router';
import { ActionState } from '../../core/ui/action-state';
import { Crumb, PageHeader } from '../../core/ui/page-header';
import { InventoryApi, Unit, UNITS_URL } from './inventory-api';

/**
 * Creates a unit, or renames one when the address has its ID, then opens it. The rules match
 * CreateUnitRequest and UpdateUnitRequest in the backend. Code and decimal places cannot be edited.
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
  selector: 'app-unit-form',
  templateUrl: './unit-form.html',
})
export class UnitForm {
  private readonly api = inject(InventoryApi);
  private readonly router = inject(Router);

  /** From the address; absent for a new unit. */
  readonly id = input<string>();

  protected readonly places = [0, 1, 2, 3, 4];
  protected readonly editing = signal<Unit | undefined>(undefined);
  protected readonly state = new ActionState();
  protected readonly form = inject(NonNullableFormBuilder).group({
    code: ['', [Validators.required, Validators.pattern(/^\s*[A-Za-z0-9][A-Za-z0-9_-]{0,19}\s*$/)]],
    name: ['', [Validators.required, Validators.pattern(/\S/), Validators.maxLength(100)]],
    decimalPlaces: [0],
  });
  protected readonly crumbs = computed<Crumb[]>(() => {
    const unit = this.editing();
    const list = { label: 'Units of measure', url: UNITS_URL };
    return unit ? [list, { label: unit.code, url: `${UNITS_URL}/${unit.id}` }] : [list];
  });
  protected readonly cancelUrl = computed(() =>
    this.id() ? `${UNITS_URL}/${this.id()}` : UNITS_URL,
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
    const { code, name, decimalPlaces } = this.form.getRawValue();
    const id = this.id();
    await this.state.run(async () => {
      const saved = id
        ? await this.api.renameUnit(id, name)
        : await this.api.createUnit({ code, name, decimalPlaces });
      await this.router.navigate([UNITS_URL, saved.id]);
    });
  }

  private async load(id: string): Promise<void> {
    this.form.controls.code.disable();
    this.form.controls.decimalPlaces.disable();
    await this.state.run(async () => {
      const unit = await this.api.unit(id);
      this.editing.set(unit);
      this.form.setValue({ code: unit.code, name: unit.name, decimalPlaces: unit.decimalPlaces });
    });
  }
}
