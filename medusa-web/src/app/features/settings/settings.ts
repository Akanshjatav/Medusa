import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { AuthService } from '../../core/auth/auth.service';
import { Permissions } from '../../core/auth/permissions';
import { ActionState } from '../../core/ui/action-state';
import { PageHeader } from '../../core/ui/page-header';
import { createField } from './setting-field';
import { ModuleSettings, SettingsApi, SettingScope } from './settings-api';

/** Shows and changes the settings of one module, for the instance or for the own organization. */
@Component({
  imports: [
    MatButtonModule,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    ReactiveFormsModule,
    PageHeader,
  ],
  selector: 'app-settings',
  styleUrl: './settings.scss',
  templateUrl: './settings.html',
})
export class Settings {
  private readonly api = inject(SettingsApi);
  private readonly auth = inject(AuthService);

  /** From the address. */
  readonly moduleId = input.required<string>();

  protected readonly crumbs = [{ label: 'Modules', url: '/admin/modules' }];

  protected readonly state = new ActionState();
  protected readonly saved = signal(false);
  protected readonly module = signal<ModuleSettings | undefined>(undefined);
  protected readonly scope = signal<SettingScope>('PLATFORM');
  protected readonly organization = this.auth.user()?.organization.name ?? '';
  protected readonly mayUpdate = this.auth.hasPermission(Permissions.configurationUpdate);
  protected readonly hasOrganizationSettings = computed(() =>
    this.module()?.settings.some((setting) => setting.allowedScopes.includes('ORGANIZATION')),
  );
  /** Built again from the stored values whenever the module or the scope changes. */
  protected readonly fields = computed(() =>
    (this.module()?.settings ?? [])
      .filter((setting) => setting.allowedScopes.includes(this.scope()))
      .map((setting) => createField(setting, this.scope(), this.mayUpdate)),
  );

  constructor() {
    effect(() => {
      const moduleId = this.moduleId();
      untracked(() => void this.load(moduleId));
    });
  }

  protected get changed(): boolean {
    return this.fields().some((field) => field.control.value !== field.control.defaultValue);
  }

  protected choose(scope: SettingScope): void {
    this.saved.set(false);
    this.scope.set(scope);
  }

  protected discard(): void {
    this.fields().forEach((field) => field.control.reset());
  }

  protected async save(): Promise<void> {
    this.saved.set(false);
    const changed = this.fields().filter(
      (field) => field.control.value !== field.control.defaultValue,
    );
    if (this.state.busy() || !changed.length) {
      return;
    }
    if (changed.some((field) => field.control.invalid)) {
      changed.forEach((field) => field.control.markAsTouched());
      return;
    }
    const values = Object.fromEntries(
      changed.map((field) => [field.setting.key, field.control.value || null]),
    );
    this.saved.set(
      await this.state.run(async () => {
        this.module.set(await this.api.update(this.moduleId(), this.scope(), values));
      }),
    );
  }

  private async load(moduleId: string): Promise<void> {
    this.module.set(undefined);
    await this.state.run(async () => this.module.set(await this.api.get(moduleId)));
  }
}
