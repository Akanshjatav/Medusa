import { Component, inject, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatTableModule } from '@angular/material/table';
import { RouterLink } from '@angular/router';
import { ActionState } from '../../core/ui/action-state';
import { PageHeader } from '../../core/ui/page-header';
import { Webhook, WebhookApi, WEBHOOKS_URL } from './webhook-api';

/** The organization's webhooks: outside systems that receive chosen events. */
@Component({
  imports: [MatButtonModule, MatTableModule, PageHeader, RouterLink],
  selector: 'app-webhooks',
  styles: `
    .url {
      color: var(--mds-muted);
      font-family: ui-monospace, monospace;
      font-size: 0.8125rem;
      overflow-wrap: anywhere;
    }
  `,
  template: `
    <app-page-header title="Webhooks">
      <a matButton="filled" [routerLink]="[url, 'new']">New webhook</a>
    </app-page-header>
    <section class="panel flush">
      <div class="toolbar">
        <span>Each one receives the events it chooses, signed with its own secret.</span>
      </div>
      <p class="error" role="alert">{{ state.error() }}</p>
      @if (webhooks(); as webhooks) {
        @if (webhooks.length) {
          <div class="table">
            <table mat-table [dataSource]="webhooks">
              <ng-container matColumnDef="name">
                <th mat-header-cell *matHeaderCellDef>Webhook</th>
                <td mat-cell *matCellDef="let webhook">
                  <strong
                    ><a [routerLink]="[url, webhook.id]">{{ webhook.name }}</a></strong
                  >
                  <div class="url">{{ webhook.url }}</div>
                </td>
              </ng-container>
              <ng-container matColumnDef="events">
                <th mat-header-cell *matHeaderCellDef>Events</th>
                <td mat-cell *matCellDef="let webhook">{{ webhook.events.length }}</td>
              </ng-container>
              <ng-container matColumnDef="status">
                <th mat-header-cell *matHeaderCellDef>Status</th>
                <td mat-cell *matCellDef="let webhook">
                  <span class="chip" [class.good]="webhook.active">{{
                    webhook.active ? 'On' : 'Off'
                  }}</span>
                </td>
              </ng-container>
              <ng-container matColumnDef="failed">
                <th mat-header-cell *matHeaderCellDef>Failed</th>
                <td mat-cell *matCellDef="let webhook">
                  @if (webhook.failedDeliveries) {
                    <span class="chip bad">{{ webhook.failedDeliveries }}</span>
                  } @else {
                    <span class="muted">None</span>
                  }
                </td>
              </ng-container>
              <tr mat-header-row *matHeaderRowDef="columns"></tr>
              <tr mat-row *matRowDef="let row; columns: columns"></tr>
            </table>
          </div>
        } @else {
          <p class="empty">No webhooks yet.</p>
        }
      } @else if (state.busy()) {
        <p class="empty">Loading…</p>
      }
    </section>
  `,
})
export class Webhooks implements OnInit {
  private readonly api = inject(WebhookApi);

  protected readonly url = WEBHOOKS_URL;
  protected readonly columns = ['name', 'events', 'status', 'failed'];
  protected readonly webhooks = signal<readonly Webhook[] | undefined>(undefined);
  protected readonly state = new ActionState();

  ngOnInit(): void {
    void this.state.run(async () => this.webhooks.set(await this.api.list()));
  }
}
