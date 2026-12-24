import { DatePipe } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatTableModule } from '@angular/material/table';
import { AuthService } from '../../core/auth/auth.service';
import { Permissions } from '../../core/auth/permissions';
import { ActionState } from '../../core/ui/action-state';
import { PageHeader } from '../../core/ui/page-header';
import { DeliveryStatus, EventApi, EventDelivery } from './event-api';

/**
 * Events passed from one module to another, by delivery status. Stuck ones failed too often and wait
 * for someone to deliver them again, once the cause is fixed.
 */
@Component({
  imports: [DatePipe, MatButtonModule, MatButtonToggleModule, MatTableModule, PageHeader],
  selector: 'app-events',
  templateUrl: './events.html',
  styles: `
    .type {
      font-family: ui-monospace, monospace;
      font-size: 0.8125rem;
    }
    .reason {
      max-width: 28rem;
      min-width: 10rem;
      overflow-wrap: break-word;
    }
  `,
})
export class Events implements OnInit {
  private readonly api = inject(EventApi);
  private readonly auth = inject(AuthService);

  protected readonly statuses: readonly { value: DeliveryStatus; label: string }[] = [
    { value: 'STUCK', label: 'Stuck' },
    { value: 'PENDING', label: 'Waiting' },
    { value: 'DELIVERED', label: 'Delivered' },
    { value: 'SKIPPED', label: 'Skipped' },
  ];
  protected readonly columns = ['occurredAt', 'type', 'receiver', 'attempts', 'reason', 'action'];
  protected readonly status = signal<DeliveryStatus>('STUCK');
  protected readonly deliveries = signal<readonly EventDelivery[] | undefined>(undefined);
  protected readonly retried = signal('');
  protected readonly state = new ActionState();
  protected readonly mayRetry = this.auth.hasPermission(Permissions.eventRetry);

  ngOnInit(): void {
    void this.state.run(() => this.reload());
  }

  protected show(status: DeliveryStatus): void {
    this.status.set(status);
    this.retried.set('');
    void this.state.run(() => this.reload());
  }

  protected async retry(delivery: EventDelivery): Promise<void> {
    this.retried.set('');
    await this.state.run(async () => {
      await this.api.retry(delivery.id);
      await this.reload();
      this.retried.set(
        `Tried ${delivery.type} again for ${delivery.receiver}. Its new status is under the other tabs.`,
      );
    });
  }

  private async reload(): Promise<void> {
    this.deliveries.set(undefined);
    this.deliveries.set(await this.api.list(this.status()));
  }
}
