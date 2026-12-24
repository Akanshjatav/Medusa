import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { APP_CONFIG } from '../../core/config/app-config';

export type DeliveryStatus = 'PENDING' | 'DELIVERED' | 'SKIPPED' | 'STUCK';

/** One event's delivery to one receiver. */
export interface EventDelivery {
  readonly id: string;
  readonly eventId: string;
  readonly type: string;
  readonly occurredAt: string;
  /** moduleId:name */
  readonly receiver: string;
  readonly status: DeliveryStatus;
  readonly attempts: number;
  readonly nextAttemptAt: string;
  readonly lastError: string | null;
  readonly finishedAt: string | null;
}

@Injectable({ providedIn: 'root' })
export class EventApi {
  private readonly http = inject(HttpClient);
  private readonly url = `${inject(APP_CONFIG).apiBaseUrl}/api/v1/platform/events/deliveries`;

  /** The newest 200 with the status. */
  list(status: DeliveryStatus): Promise<EventDelivery[]> {
    return firstValueFrom(this.http.get<EventDelivery[]>(this.url, { params: { status } }));
  }

  retry(id: string): Promise<void> {
    return firstValueFrom(
      this.http.post<void>(`${this.url}/${encodeURIComponent(id)}/retry`, null),
    );
  }
}
