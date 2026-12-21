import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatTableModule } from '@angular/material/table';
import { Router, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { ActionState } from '../../core/ui/action-state';
import { ConfirmDialog, ConfirmDialogData } from '../../core/ui/confirm-dialog';
import { PageHeader } from '../../core/ui/page-header';
import { ReasonDialog } from './reason-dialog';
import {
  newActionKey,
  REVERSE_STOCK,
  STOCK_DOCUMENTS_URL,
  StockApi,
  StockDocument,
  TYPE_LABELS,
  TYPE_PERMISSIONS,
} from './stock-api';
import { StockStatus } from './stock-status';

/** One stock document. A draft can be posted or cancelled, a posted one only reversed. */
@Component({
  imports: [
    DatePipe,
    DecimalPipe,
    MatButtonModule,
    MatTableModule,
    PageHeader,
    RouterLink,
    StockStatus,
  ],
  selector: 'app-stock-document',
  styles: `
    .lines {
      margin-top: 1.25rem;
    }
  `,
  templateUrl: './stock-document.html',
})
export class StockDocumentDetail {
  private readonly api = inject(StockApi);
  private readonly auth = inject(AuthService);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);

  /** From the address. */
  readonly id = input.required<string>();

  protected readonly url = STOCK_DOCUMENTS_URL;
  protected readonly crumbs = [{ label: 'Stock documents', url: STOCK_DOCUMENTS_URL }];
  protected readonly columns = ['product', 'quantity', 'change'];
  protected readonly userId = this.auth.user()?.id;
  protected readonly document = signal<StockDocument | undefined>(undefined);
  protected readonly state = new ActionState();
  protected readonly title = computed(() => {
    const document = this.document();
    if (!document) {
      return 'Stock document';
    }
    const label = TYPE_LABELS[document.type];
    return document.reference ? `${label} · ${document.reference}` : label;
  });
  protected readonly mayFinish = computed(() => {
    const document = this.document();
    return document?.status === 'DRAFT' && this.auth.hasPermission(TYPE_PERMISSIONS[document.type]);
  });
  protected readonly mayReverse = computed(() => {
    const document = this.document();
    return (
      document?.status === 'POSTED' &&
      document.type !== 'REVERSAL' &&
      !document.reversedById &&
      this.auth.hasPermission(REVERSE_STOCK)
    );
  });

  constructor() {
    effect(() => {
      const id = this.id();
      untracked(() => void this.load(id));
    });
  }

  protected async post(document: StockDocument): Promise<void> {
    await this.state.run(async () =>
      this.document.set(await this.api.change(document.id, newActionKey(), 'post')),
    );
  }

  protected async cancel(document: StockDocument): Promise<void> {
    const data: ConfirmDialogData = {
      title: 'Cancel this draft?',
      message:
        'It stays in the list as cancelled and can no longer be posted. Stock does not change.',
      action: 'Cancel draft',
    };
    const dialog = this.dialog.open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, {
      data,
    });
    if (await firstValueFrom(dialog.afterClosed())) {
      await this.state.run(async () =>
        this.document.set(await this.api.change(document.id, newActionKey(), 'cancel')),
      );
    }
  }

  protected async reverse(document: StockDocument): Promise<void> {
    const data: ConfirmDialogData = {
      title: `Reverse this ${TYPE_LABELS[document.type].toLowerCase()}?`,
      message:
        'A new document moves the same stock the other way. This one stays as it is, and it can be reversed only once.',
      action: 'Reverse',
    };
    const dialog = this.dialog.open<ReasonDialog, ConfirmDialogData, string>(ReasonDialog, {
      data,
      width: '32rem',
    });
    const reason = await firstValueFrom(dialog.afterClosed());
    if (reason) {
      await this.state.run(async () => {
        const reversal = await this.api.reverse(document.id, newActionKey(), reason);
        await this.router.navigate([STOCK_DOCUMENTS_URL, reversal.id]);
      });
    }
  }

  private async load(id: string): Promise<void> {
    this.document.set(undefined);
    await this.state.run(async () => this.document.set(await this.api.document(id)));
  }
}
