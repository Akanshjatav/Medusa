import { Injectable } from '@angular/core';

const KEY = 'medusa.session';

interface StoredToken {
  readonly token: string;
  readonly expiresAt: number;
}

/**
 * Keeps the access token in sessionStorage: it survives a page reload, is not shared with other
 * tabs, and is gone when the tab closes.
 */
@Injectable({ providedIn: 'root' })
export class TokenStore {
  /** The token, or undefined when there is none or it has expired. */
  get(): string | undefined {
    const stored = this.read();
    return stored && stored.expiresAt > Date.now() ? stored.token : undefined;
  }

  set(token: string, expiresAt: string): void {
    const stored: StoredToken = { token, expiresAt: Date.parse(expiresAt) };
    sessionStorage.setItem(KEY, JSON.stringify(stored));
  }

  clear(): void {
    sessionStorage.removeItem(KEY);
  }

  private read(): StoredToken | undefined {
    try {
      return JSON.parse(sessionStorage.getItem(KEY) ?? 'null') ?? undefined;
    } catch {
      return undefined;
    }
  }
}
