import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { APP_CONFIG } from '../../core/config/app-config';

export const WEBHOOKS_URL = '/admin/webhooks';

export interface Webhook {
  readonly id: string;
  readonly name: string;
  readonly url: string;
  readonly events: readonly string[];
  readonly active: boolean;
  /** Only right after creating it or making a new secret. */
  readonly secret: string | null;
  readonly failedDeliveries: number;
  readonly createdAt: string;
  readonly updatedAt: string;
}

export interface WebhookChange {
  readonly name: string;
  readonly url: string;
  readonly events: readonly string[];
  readonly active: boolean;
}

export interface WebhookEvent {
  readonly type: string;
  readonly description: string;
  readonly moduleId: string;
}

export interface WebhookDelivery {
  readonly id: string;
  readonly eventId: string;
  readonly eventType: string;
  readonly occurredAt: string;
  readonly status: 'PENDING' | 'DELIVERED' | 'FAILED' | 'SKIPPED';
  readonly attempts: number;
  readonly statusCode: number | null;
  readonly responseMs: number | null;
  readonly lastError: string | null;
  readonly responseExcerpt: string | null;
  readonly nextAttemptAt: string;
  readonly finishedAt: string | null;
}

@Injectable({ providedIn: 'root' })
export class WebhookApi {
  private readonly http = inject(HttpClient);
  private readonly url = `${inject(APP_CONFIG).apiBaseUrl}/api/v1/platform/webhooks`;

  events(): Promise<WebhookEvent[]> {
    return firstValueFrom(this.http.get<WebhookEvent[]>(`${this.url}/events`));
  }

  list(): Promise<Webhook[]> {
    return firstValueFrom(this.http.get<Webhook[]>(this.url));
  }

  get(id: string): Promise<Webhook> {
    return firstValueFrom(this.http.get<Webhook>(this.path(id)));
  }

  create(change: WebhookChange): Promise<Webhook> {
    return firstValueFrom(this.http.post<Webhook>(this.url, change));
  }

  update(id: string, change: WebhookChange): Promise<Webhook> {
    return firstValueFrom(this.http.put<Webhook>(this.path(id), change));
  }

  delete(id: string): Promise<void> {
    return firstValueFrom(this.http.delete<void>(this.path(id)));
  }

  newSecret(id: string): Promise<Webhook> {
    return firstValueFrom(this.http.post<Webhook>(`${this.path(id)}/secret`, null));
  }

  deliveries(id: string): Promise<WebhookDelivery[]> {
    return firstValueFrom(this.http.get<WebhookDelivery[]>(`${this.path(id)}/deliveries`));
  }

  retry(id: string, deliveryId: string): Promise<void> {
    return firstValueFrom(
      this.http.post<void>(
        `${this.path(id)}/deliveries/${encodeURIComponent(deliveryId)}/retry`,
        null,
      ),
    );
  }

  private path(id: string): string {
    return `${this.url}/${encodeURIComponent(id)}`;
  }
}
