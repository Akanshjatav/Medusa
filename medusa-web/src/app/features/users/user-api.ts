import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { APP_CONFIG } from '../../core/config/app-config';
import { Direction } from '../../core/ui/list-query';

export interface User {
  readonly id: string;
  readonly username: string;
  readonly email: string;
  readonly active: boolean;
  /** Role codes. */
  readonly roles: readonly string[];
  /** Set while too many wrong passwords keep the account locked. */
  readonly lockedUntil?: string | null;
  /** The user must choose a new password at the next login. */
  readonly passwordChangeRequired?: boolean;
  readonly createdAt: string;
  readonly updatedAt: string;
}

export const USER_SORTS = ['username', 'email', 'active', 'createdAt'] as const;
export type UserSort = (typeof USER_SORTS)[number];

export interface UserQuery {
  readonly page: number;
  readonly size: number;
  readonly search: string;
  readonly sort: UserSort;
  readonly direction: Direction;
}

export interface UserPage {
  readonly items: readonly User[];
  readonly page: number;
  readonly size: number;
  readonly totalItems: number;
}

export interface NewUser {
  readonly username: string;
  readonly email: string;
  readonly password: string;
}

export interface Role {
  readonly id: string;
  readonly code: string;
  readonly name: string;
  readonly description: string;
}

/** The users of the logged-in user's organization. */
@Injectable({ providedIn: 'root' })
export class UserApi {
  private readonly http = inject(HttpClient);
  private readonly platform = `${inject(APP_CONFIG).apiBaseUrl}/api/v1/platform`;

  list({ page, size, search, sort, direction }: UserQuery): Promise<UserPage> {
    const params = { page, size, sort, direction, ...(search ? { search } : {}) };
    return firstValueFrom(this.http.get<UserPage>(`${this.platform}/users`, { params }));
  }

  get(id: string): Promise<User> {
    return firstValueFrom(this.http.get<User>(`${this.platform}/users/${encodeURIComponent(id)}`));
  }

  create(user: NewUser): Promise<User> {
    return firstValueFrom(this.http.post<User>(`${this.platform}/users`, user));
  }

  change(id: string, operation: 'activate' | 'deactivate'): Promise<User> {
    return firstValueFrom(this.http.post<User>(`${this.platform}/users/${id}/${operation}`, null));
  }

  roles(): Promise<Role[]> {
    return firstValueFrom(this.http.get<Role[]>(`${this.platform}/roles`));
  }

  resetPassword(id: string, temporaryPassword: string): Promise<User> {
    return firstValueFrom(
      this.http.post<User>(`${this.platform}/users/${id}/password`, { temporaryPassword }),
    );
  }

  unlock(id: string): Promise<User> {
    return firstValueFrom(this.http.post<User>(`${this.platform}/users/${id}/unlock`, null));
  }

  assignRoles(id: string, roleIds: readonly string[]): Promise<User> {
    return firstValueFrom(this.http.put<User>(`${this.platform}/users/${id}/roles`, { roleIds }));
  }
}
