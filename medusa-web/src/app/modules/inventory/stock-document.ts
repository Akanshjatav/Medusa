import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatTableModule } from '@angular/material/table';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { ActionState } from '../../core/ui/action-state';
import { ConfirmDialog, ConfirmDialogData } from '../../core/ui/confirm-dialog';
import { PageHeader } from '../../core/ui/page-header';
import {
  canBeReversed,
  documentTitle,
  newActionKey,
  REVERSE_STOCK,
  STOCK_DOCUMENTS_URL,
  StockApi,
  StockDocument,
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
    .reversals {
      display: flex;
      flex-wrap: wrap;
      gap: 0.25rem 1rem;
    }
  `,
  templateUrl: './stock-document.html',
})
export class StockDocumentDetail {
  private readonly api = inject(StockApi);
  private readonly auth = inject(AuthService);
  private readonly dialog = inject(MatDialog);

  /** From the address. */
  readonly id = input.required<string>();

  protected readonly url = STOCK_DOCUMENTS_URL;
  protected readonly crumbs = [{ label: 'Stock documents', url: STOCK_DOCUMENTS_URL }];
  protected readonly columns = computed(() =>
    this.document()?.reversedByIds.length
      ? ['product', 'quantity', 'change', 'reversed']
      : ['product', 'quantity', 'change'],
  );
  protected readonly userId = this.auth.user()?.id;
  protected readonly document = signal<StockDocument | undefined>(undefined);
  protected readonly state = new ActionState();
  protected readonly title = computed(() => {
    const document = this.document();
    return document ? documentTitle(document) : 'Stock document';
  });
  protected readonly mayFinish = computed(() => {
    const document = this.document();
    return document?.status === 'DRAFT' && this.auth.hasPermission(TYPE_PERMISSIONS[document.type]);
  });
  protected readonly mayReverse = computed(() => {
    const document = this.document();
    return !!document && canBeReversed(document) && this.auth.hasPermission(REVERSE_STOCK);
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

  private async load(id: string): Promise<void> {
    this.document.set(undefined);
    await this.state.run(async () => this.document.set(await this.api.document(id)));
  }
}
