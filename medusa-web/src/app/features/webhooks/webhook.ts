import { DatePipe } from '@angular/common';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatTableModule } from '@angular/material/table';
import { Router, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { ActionState } from '../../core/ui/action-state';
import { ConfirmDialog, ConfirmDialogData } from '../../core/ui/confirm-dialog';
import { Crumb, PageHeader } from '../../core/ui/page-header';
import { Webhook, WebhookApi, WebhookDelivery, WebhookEvent, WEBHOOKS_URL } from './webhook-api';

/**
 * One webhook: where it sends, which events, and what was sent. Without an ID it creates one. The
 * secret is shown once, right after it is made.
 */
@Component({
  imports: [
    DatePipe,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatInputModule,
    MatTableModule,
    PageHeader,
    ReactiveFormsModule,
    RouterLink,
  ],
  selector: 'app-webhook',
  styles: `
    fieldset {
      display: flex;
      flex-direction: column;
      gap: 0.125rem;
      margin: 0;
      padding: 0;
      border: 0;
    }
    legend {
      padding: 0 0 0.25rem;
      font-weight: 600;
    }
    .key {
      display: block;
      color: var(--mds-muted);
      font-family: ui-monospace, monospace;
      font-size: 0.75rem;
    }
    .secret {
      border-left: 4px solid var(--mds-accent);
    }
    .secret code {
      display: block;
      margin: 0.5rem 0;
      padding: 0.5rem 0.75rem;
      border-radius: 6px;
      background: var(--mds-line);
      font-size: 0.875rem;
      overflow-wrap: anywhere;
      user-select: all;
    }
    h2 {
      margin: 0 0 0.5rem;
      font-size: 1rem;
    }
    .reason {
      max-width: 24rem;
      overflow-wrap: break-word;
    }
  `,
  templateUrl: './webhook.html',
})
export class WebhookPage {
  private readonly api = inject(WebhookApi);
  private readonly builder = inject(NonNullableFormBuilder);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);

  /** From the address; absent for a new webhook. */
  readonly id = input<string>();

  protected readonly url = WEBHOOKS_URL;
  protected readonly webhook = signal<Webhook | undefined>(undefined);
  /** Shown once after it was made; gone when the page is left. A new webhook's comes from its creation. */
  protected readonly secret = signal<string | null>(
    (this.router.currentNavigation()?.extras.state as { secret?: string } | undefined)?.secret ??
      null,
  );
  protected readonly events = signal<readonly WebhookEvent[]>([]);
  protected readonly chosen = signal<ReadonlySet<string>>(new Set());
  protected readonly deliveries = signal<readonly WebhookDelivery[]>([]);
  protected readonly columns = [
    'occurredAt',
    'eventType',
    'status',
    'attempts',
    'answer',
    'action',
  ];
  protected readonly state = new ActionState();
  protected readonly saved = signal('');
  protected readonly form = this.builder.group({
    name: ['', [Validators.required, Validators.pattern(/\S/), Validators.maxLength(100)]],
    url: [
      '',
      [Validators.required, Validators.maxLength(2000), Validators.pattern(/^https?:\/\/\S+$/)],
    ],
    active: [true],
  });
  protected readonly title = computed(
    () => this.webhook()?.name ?? (this.id() ? 'Webhook' : 'New webhook'),
  );
  protected readonly crumbs: Crumb[] = [{ label: 'Webhooks', url: WEBHOOKS_URL }];
  protected readonly noEvents = signal(false);

  constructor() {
    void this.state.run(async () => this.events.set(await this.api.events()));
    effect(() => {
      const id = this.id();
      untracked(() => {
        if (id) {
          void this.state.run(async () => {
            this.show(await this.api.get(id));
            this.deliveries.set(await this.api.deliveries(id));
          });
        }
      });
    });
  }

  protected toggle(type: string, on: boolean): void {
    const next = new Set(this.chosen());
    if (on) {
      next.add(type);
    } else {
      next.delete(type);
    }
    this.chosen.set(next);
    this.noEvents.set(false);
  }

  protected async save(): Promise<void> {
    this.noEvents.set(this.chosen().size === 0);
    if (this.form.invalid || this.noEvents() || this.state.busy()) {
      this.form.markAllAsTouched();
      return;
    }
    const { name, url, active } = this.form.getRawValue();
    const change = {
      name: name.trim(),
      url: url.trim(),
      active,
      events: [...this.chosen()].sort(),
    };
    const webhook = this.webhook();
    this.saved.set('');
    await this.state.run(async () => {
      if (webhook) {
        this.show(await this.api.update(webhook.id, change));
        this.saved.set('Saved.');
      } else {
        const created = await this.api.create(change);
        // The page for the new webhook is another page, so the secret travels with the navigation.
        await this.router.navigate([WEBHOOKS_URL, created.id], {
          replaceUrl: true,
          state: { secret: created.secret },
        });
      }
    });
  }

  protected async newSecret(webhook: Webhook): Promise<void> {
    const data: ConfirmDialogData = {
      title: 'Make a new secret?',
      message:
        'The old secret stops working at once. Give the new one to the receiving system straight away.',
      action: 'Make a new secret',
    };
    if (!(await this.confirm(data))) {
      return;
    }
    await this.state.run(async () => this.show(await this.api.newSecret(webhook.id)));
  }

  protected async delete(webhook: Webhook): Promise<void> {
    const data: ConfirmDialogData = {
      title: `Delete ${webhook.name}?`,
      message: 'Nothing more is sent to it, and its delivery log is removed.',
      action: 'Delete',
    };
    if (!(await this.confirm(data))) {
      return;
    }
    await this.state.run(async () => {
      await this.api.delete(webhook.id);
      await this.router.navigate([WEBHOOKS_URL]);
    });
  }

  protected async retry(webhook: Webhook, delivery: WebhookDelivery): Promise<void> {
    await this.state.run(async () => {
      await this.api.retry(webhook.id, delivery.id);
      this.deliveries.set(await this.api.deliveries(webhook.id));
      this.show(await this.api.get(webhook.id));
    });
  }

  protected answer(delivery: WebhookDelivery): string {
    const parts = [
      delivery.statusCode ? `HTTP ${delivery.statusCode}` : '',
      delivery.responseMs !== null ? `${delivery.responseMs} ms` : '',
    ].filter((part) => part);
    return parts.join(', ');
  }

  protected statusLabel(delivery: WebhookDelivery): string {
    return { PENDING: 'Waiting', DELIVERED: 'Delivered', FAILED: 'Failed', SKIPPED: 'Skipped' }[
      delivery.status
    ];
  }

  private confirm(data: ConfirmDialogData): Promise<boolean | undefined> {
    return firstValueFrom(
      this.dialog
        .open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, { data })
        .afterClosed(),
    );
  }

  private show(webhook: Webhook): void {
    this.webhook.set(webhook);
    if (webhook.secret) {
      this.secret.set(webhook.secret);
    }
    this.chosen.set(new Set(webhook.events));
    this.form.reset({ name: webhook.name, url: webhook.url, active: webhook.active });
  }
}
