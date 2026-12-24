import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { APP_CONFIG } from '../../core/config/app-config';

/** AMBER needs a look while the system keeps working; RED means something is broken. */
export type HealthStatus = 'GREEN' | 'AMBER' | 'RED';

export interface HealthCard {
  readonly key: string;
  readonly name: string;
  readonly status: HealthStatus;
  readonly summary: string;
  readonly detail: string | null;
  /** Where to look next in the application. */
  readonly link: string | null;
}

export interface SystemHealthReport {
  readonly status: HealthStatus;
  readonly checkedAt: string;
  readonly cards: readonly HealthCard[];
}

@Injectable({ providedIn: 'root' })
export class SystemHealthApi {
  private readonly http = inject(HttpClient);
  private readonly url = `${inject(APP_CONFIG).apiBaseUrl}/api/v1/platform/system/health`;

  check(): Promise<SystemHealthReport> {
    return firstValueFrom(this.http.get<SystemHealthReport>(this.url));
  }
}
