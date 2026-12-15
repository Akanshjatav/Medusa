import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { APP_CONFIG } from '../../core/config/app-config';

/** PLATFORM is the whole instance; ORGANIZATION is the logged-in user's own organization. */
export type SettingScope = 'PLATFORM' | 'ORGANIZATION';

/** All values are text, whatever the type. Null means that no value is set. */
export interface Setting {
  readonly key: string;
  readonly description: string;
  readonly type: 'STRING' | 'INTEGER' | 'DECIMAL' | 'BOOLEAN';
  readonly required: boolean;
  readonly allowedScopes: readonly SettingScope[];
  readonly minimum: number | null;
  readonly maximum: number | null;
  readonly maxLength: number | null;
  readonly allowedValues: readonly string[];
  readonly defaultValue: string | null;
  readonly platformValue: string | null;
  readonly organizationValue: string | null;
  readonly effectiveValue: string | null;
}

export interface ModuleSettings {
  readonly moduleId: string;
  readonly moduleName: string;
  readonly settings: readonly Setting[];
}

@Injectable({ providedIn: 'root' })
export class SettingsApi {
  private readonly http = inject(HttpClient);
  private readonly url = `${inject(APP_CONFIG).apiBaseUrl}/api/v1/platform/configurations`;

  get(moduleId: string): Promise<ModuleSettings> {
    return firstValueFrom(
      this.http.get<ModuleSettings>(`${this.url}/${encodeURIComponent(moduleId)}`),
    );
  }

  /** Changes only the given settings. Null removes a value. */
  update(
    moduleId: string,
    scope: SettingScope,
    values: Readonly<Record<string, string | null>>,
  ): Promise<ModuleSettings> {
    return firstValueFrom(
      this.http.put<ModuleSettings>(`${this.url}/${encodeURIComponent(moduleId)}`, {
        scope,
        values,
      }),
    );
  }
}
