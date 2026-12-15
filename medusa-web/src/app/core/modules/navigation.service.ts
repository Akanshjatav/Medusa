import { HttpClient } from '@angular/common/http';
import { computed, inject, Injectable, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { AuthService } from '../auth/auth.service';
import { APP_CONFIG } from '../config/app-config';
import { FRONTEND_MODULES } from './frontend-module';

interface NavigationItem {
  readonly moduleId: string;
  readonly moduleName: string;
  readonly routeKey: string;
  readonly label: string;
}

export interface NavigationEntry {
  /** The module's display name. The menu groups entries by it. */
  readonly moduleName: string;
  readonly routeKey: string;
  readonly label: string;
  readonly url: string;
}

/**
 * The menu entries of active modules that the user may open. The backend decides which they are
 * and names each by a route key. Only keys of compiled modules become links; the rest are left out.
 */
@Injectable({ providedIn: 'root' })
export class NavigationService {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthService);
  private readonly url = `${inject(APP_CONFIG).apiBaseUrl}/api/v1/platform/navigation`;
  private readonly paths = new Map(
    inject(FRONTEND_MODULES).flatMap(({ moduleId, routes }) =>
      routes.map(({ routeKey, path }) => [`${moduleId} ${routeKey}`, path] as const),
    ),
  );
  private readonly loaded = signal<{ userId?: string; items: readonly NavigationItem[] }>({
    items: [],
  });

  /** Empty until loaded for the user who is logged in now. */
  readonly entries = computed<readonly NavigationEntry[]>(() => {
    const { userId, items } = this.loaded();
    if (!userId || userId !== this.auth.user()?.id) {
      return [];
    }
    return items.flatMap(({ moduleId, moduleName, routeKey, label }) => {
      const path = this.paths.get(`${moduleId} ${routeKey}`);
      return path === undefined ? [] : [{ moduleName, routeKey, label, url: `/apps/${path}` }];
    });
  });

  async refresh(): Promise<void> {
    const userId = this.auth.user()?.id;
    const items = await firstValueFrom(this.http.get<NavigationItem[]>(this.url));
    this.loaded.set({ userId, items });
  }
}
