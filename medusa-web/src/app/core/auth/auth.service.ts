import { HttpClient } from '@angular/common/http';
import { inject, Injectable, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { APP_CONFIG } from '../config/app-config';
import { CurrentUser, LoginResponse } from './auth.models';
import { TokenStore } from './token-store';

/** Who is logged in. Permission checks here only decide what to show; the backend enforces them. */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly tokens = inject(TokenStore);
  private readonly api = `${inject(APP_CONFIG).apiBaseUrl}/api/v1/auth`;
  private readonly currentUser = signal<CurrentUser | undefined>(undefined);

  readonly user = this.currentUser.asReadonly();

  async login(username: string, password: string): Promise<void> {
    const response = await firstValueFrom(
      this.http.post<LoginResponse>(`${this.api}/login`, { username, password }),
    );
    this.tokens.set(response.accessToken, response.expiresAt);
    try {
      await this.loadUser();
    } catch (error) {
      this.logout();
      throw error;
    }
  }

  /**
   * Changes your own password. The backend stops accepting your other tokens, so the one it returns
   * replaces the stored token.
   */
  async changePassword(currentPassword: string, newPassword: string): Promise<void> {
    const response = await firstValueFrom(
      this.http.post<LoginResponse>(`${this.api}/password`, { currentPassword, newPassword }),
    );
    this.tokens.set(response.accessToken, response.expiresAt);
    await this.loadUser();
  }

  /** Forgets the token. The backend keeps no session, so there is nothing to end there. */
  logout(): void {
    this.tokens.clear();
    this.currentUser.set(undefined);
  }

  /** Uses a stored token to load the user after a page reload. False when a login is needed. */
  async restore(): Promise<boolean> {
    if (!this.tokens.get()) {
      this.logout();
      return false;
    }
    if (!this.currentUser()) {
      await this.loadUser();
    }
    return true;
  }

  /** Fetches the user again, for example after their own roles changed. */
  reload(): Promise<void> {
    return this.loadUser();
  }

  hasPermission(permission: string): boolean {
    return this.currentUser()?.permissions.includes(permission) ?? false;
  }

  private async loadUser(): Promise<void> {
    this.currentUser.set(await firstValueFrom(this.http.get<CurrentUser>(`${this.api}/me`)));
  }
}
