import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { APP_CONFIG } from '../config/app-config';

/** A list's filters, sorting and columns. Only the page that saved them knows what they mean. */
export type ViewSettings = Readonly<Record<string, string | number | boolean | readonly string[]>>;

export interface SavedView {
  readonly id: string;
  /** Such as inventory.products. */
  readonly list: string;
  readonly name: string;
  /** Whether everyone in the organization sees it. */
  readonly shared: boolean;
  /** Whether the logged-in user created it. */
  readonly mine: boolean;
  /** Whether the logged-in user may change or delete it. */
  readonly editable: boolean;
  readonly ownerName: string;
  readonly settings: ViewSettings;
  readonly createdAt: string;
  readonly updatedAt: string;
}

export interface ViewChanges {
  readonly name: string;
  readonly shared: boolean;
  readonly settings: ViewSettings;
}

/** Saved views of lists (decision 33): the user's own and the shared ones. */
@Injectable({ providedIn: 'root' })
export class SavedViewApi {
  private readonly http = inject(HttpClient);
  private readonly url = `${inject(APP_CONFIG).apiBaseUrl}/api/v1/platform/saved-views`;

  /** Shared views first, then the user's own, each by name. */
  list(list: string): Promise<readonly SavedView[]> {
    return firstValueFrom(this.http.get<SavedView[]>(this.url, { params: { list } }));
  }

  create(list: string, view: ViewChanges): Promise<SavedView> {
    return firstValueFrom(this.http.post<SavedView>(this.url, { list, view }));
  }

  update(id: string, view: ViewChanges): Promise<SavedView> {
    return firstValueFrom(this.http.put<SavedView>(`${this.url}/${id}`, view));
  }

  delete(id: string): Promise<void> {
    return firstValueFrom(this.http.delete<void>(`${this.url}/${id}`));
  }
}

/** Whether two settings say the same, whatever the order of their entries. */
export function sameSettings(a: ViewSettings, b: ViewSettings): boolean {
  const keys = new Set([...Object.keys(a), ...Object.keys(b)]);
  return [...keys].every((key) => JSON.stringify(a[key] ?? '') === JSON.stringify(b[key] ?? ''));
}
