import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { APP_CONFIG } from '../../core/config/app-config';

export type TransferAction = 'CREATE' | 'UPDATE' | 'UNCHANGED' | 'BLOCKED';
export type TransferKind = 'SETTING' | 'CUSTOM_FIELD' | 'SAVED_VIEW' | 'PACKAGE';

export interface TransferItem {
  readonly kind: TransferKind;
  readonly name: string;
  readonly action: TransferAction;
  readonly detail: string | null;
}

/** What an import does, or would do. */
export interface TransferPlan {
  readonly sourceInstance: string;
  readonly exportedAt: string;
  /** Whether nothing is blocked. */
  readonly applicable: boolean;
  readonly applied: boolean;
  readonly items: readonly TransferItem[];
}

export interface ExportedFile {
  readonly name: string;
  readonly content: string;
}

/** Moving settings, custom fields and shared views between installations (decision 34). */
@Injectable({ providedIn: 'root' })
export class TransferApi {
  private readonly http = inject(HttpClient);
  private readonly url = `${inject(APP_CONFIG).apiBaseUrl}/api/v1/platform/configuration-transfer`;

  async export(): Promise<ExportedFile> {
    const response = await firstValueFrom(
      this.http.get(`${this.url}/export`, { observe: 'response', responseType: 'text' }),
    );
    const disposition = response.headers.get('Content-Disposition') ?? '';
    const name = /filename="([^"]+)"/.exec(disposition)?.[1] ?? 'medusa-configuration.json';
    return { name, content: response.body ?? '' };
  }

  preview(file: string): Promise<TransferPlan> {
    return firstValueFrom(this.http.post<TransferPlan>(`${this.url}/preview`, file, JSON_BODY));
  }

  /** The plan, applied or, when something is blocked, not. */
  async import(file: string): Promise<TransferPlan> {
    try {
      return await firstValueFrom(
        this.http.post<TransferPlan>(`${this.url}/import`, file, JSON_BODY),
      );
    } catch (error) {
      if (error instanceof HttpErrorResponse && error.status === 422 && error.error?.items) {
        return error.error as TransferPlan;
      }
      throw error;
    }
  }
}

const JSON_BODY = { headers: { 'Content-Type': 'application/json' } };
