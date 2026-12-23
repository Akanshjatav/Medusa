import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { APP_CONFIG } from '../../core/config/app-config';

export const ROLES_URL = '/admin/roles';

/** A role in the list. Built-in roles are shared by every organization and never change. */
export interface RoleSummary {
  readonly id: string;
  readonly code: string;
  readonly name: string;
  readonly description: string;
  readonly builtIn: boolean;
  readonly permissionCount: number;
  readonly holderCount: number;
  readonly updatedAt: string;
}

export interface RoleDetail {
  readonly id: string;
  readonly code: string;
  readonly name: string;
  readonly description: string;
  readonly builtIn: boolean;
  /** Permission keys. */
  readonly permissions: readonly string[];
  /** Usernames of the organization's people who hold it. */
  readonly holders: readonly string[];
  readonly updatedAt: string;
}

/** The permissions of the platform or of one module. */
export interface PermissionGroup {
  readonly moduleId: string;
  readonly name: string;
  /** False when the module is switched off. */
  readonly active: boolean;
  readonly permissions: readonly {
    readonly key: string;
    readonly description: string;
    /** Whether you hold it, and so may give or take it. */
    readonly held: boolean;
  }[];
}

export interface RoleChange {
  readonly name: string;
  readonly description: string;
  readonly permissions: readonly string[];
}

export interface NewRole extends RoleChange {
  readonly code: string;
}

/** The roles of the logged-in user's organization. */
@Injectable({ providedIn: 'root' })
export class RoleApi {
  private readonly http = inject(HttpClient);
  private readonly roles = `${inject(APP_CONFIG).apiBaseUrl}/api/v1/platform/roles`;

  list(): Promise<RoleSummary[]> {
    return firstValueFrom(this.http.get<RoleSummary[]>(this.roles));
  }

  get(id: string): Promise<RoleDetail> {
    return firstValueFrom(this.http.get<RoleDetail>(`${this.roles}/${encodeURIComponent(id)}`));
  }

  permissions(): Promise<PermissionGroup[]> {
    return firstValueFrom(this.http.get<PermissionGroup[]>(`${this.roles}/permissions`));
  }

  create(role: NewRole): Promise<RoleDetail> {
    return firstValueFrom(this.http.post<RoleDetail>(this.roles, role));
  }

  update(id: string, change: RoleChange): Promise<RoleDetail> {
    return firstValueFrom(this.http.put<RoleDetail>(`${this.roles}/${id}`, change));
  }

  delete(id: string): Promise<void> {
    return firstValueFrom(this.http.delete<void>(`${this.roles}/${id}`));
  }
}
