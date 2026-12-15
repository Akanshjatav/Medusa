import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { APP_CONFIG } from '../../core/config/app-config';
import { Direction } from '../../core/ui/list-query';

export const CREATE_RECORDS = 'sample.record.create';

export interface SampleRecord {
  readonly id: string;
  readonly name: string;
  readonly description: string | null;
  readonly createdAt: string;
  /** ID of the user who created the record. */
  readonly createdBy: string;
}

export const RECORD_SORTS = ['name', 'createdAt'] as const;
export type RecordSort = (typeof RECORD_SORTS)[number];

export interface RecordQuery {
  readonly page: number;
  readonly search: string;
  readonly sort: RecordSort;
  readonly direction: Direction;
}

/** The module's settings decide the size. */
export interface SampleRecordPage {
  readonly items: readonly SampleRecord[];
  readonly page: number;
  readonly size: number;
  readonly totalItems: number;
}

export interface NewSampleRecord {
  readonly name: string;
  readonly description: string;
}

/** The records of the logged-in user's organization. */
@Injectable({ providedIn: 'root' })
export class RecordApi {
  private readonly http = inject(HttpClient);
  private readonly url = `${inject(APP_CONFIG).apiBaseUrl}/api/v1/sample/records`;

  list({ page, search, sort, direction }: RecordQuery): Promise<SampleRecordPage> {
    const params = { page, sort, direction, ...(search ? { search } : {}) };
    return firstValueFrom(this.http.get<SampleRecordPage>(this.url, { params }));
  }

  get(id: string): Promise<SampleRecord> {
    return firstValueFrom(this.http.get<SampleRecord>(`${this.url}/${encodeURIComponent(id)}`));
  }

  create(record: NewSampleRecord): Promise<SampleRecord> {
    return firstValueFrom(this.http.post<SampleRecord>(this.url, record));
  }
}
