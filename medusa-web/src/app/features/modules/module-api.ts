import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { APP_CONFIG } from '../../core/config/app-config';

export interface PlatformModule {
  readonly id: string;
  readonly name: string;
  readonly description: string;
  readonly version: string;
  readonly registrationStatus: 'REGISTERED' | 'MISSING';
  readonly activationStatus: 'ACTIVE' | 'INACTIVE';
  readonly dependencies: readonly string[];
  readonly neededBy: readonly string[];
}

export interface ModuleDetail {
  readonly module: PlatformModule;
  /** Null when the module is not installed. */
  readonly contractVersion: string | null;
  readonly needs: readonly {
    readonly moduleId: string;
    readonly name: string;
    /** Null when any version will do. */
    readonly minimumVersion: string | null;
    readonly version: string | null;
    readonly installed: boolean;
    readonly active: boolean;
    readonly fits: boolean;
  }[];
  readonly neededBy: readonly {
    readonly moduleId: string;
    readonly name: string;
    readonly active: boolean;
  }[];
  readonly permissions: readonly { readonly key: string; readonly description: string }[];
}

@Injectable({ providedIn: 'root' })
export class ModuleApi {
  private readonly http = inject(HttpClient);
  private readonly url = `${inject(APP_CONFIG).apiBaseUrl}/api/v1/platform/modules`;

  list(): Promise<PlatformModule[]> {
    return firstValueFrom(this.http.get<PlatformModule[]>(this.url));
  }

  get(id: string): Promise<ModuleDetail> {
    return firstValueFrom(this.http.get<ModuleDetail>(`${this.url}/${encodeURIComponent(id)}`));
  }

  change(id: string, operation: 'activate' | 'deactivate'): Promise<PlatformModule> {
    return firstValueFrom(
      this.http.post<PlatformModule>(`${this.url}/${encodeURIComponent(id)}/${operation}`, null),
    );
  }
}
