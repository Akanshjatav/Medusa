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
}

@Injectable({ providedIn: 'root' })
export class ModuleApi {
  private readonly http = inject(HttpClient);
  private readonly url = `${inject(APP_CONFIG).apiBaseUrl}/api/v1/platform/modules`;

  list(): Promise<PlatformModule[]> {
    return firstValueFrom(this.http.get<PlatformModule[]>(this.url));
  }

  change(id: string, operation: 'activate' | 'deactivate'): Promise<PlatformModule> {
    return firstValueFrom(
      this.http.post<PlatformModule>(`${this.url}/${encodeURIComponent(id)}/${operation}`, null),
    );
  }
}
