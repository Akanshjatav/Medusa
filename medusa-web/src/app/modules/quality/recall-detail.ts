import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatTableModule } from '@angular/material/table';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { ActionState } from '../../core/ui/action-state';
import { PageHeader } from '../../core/ui/page-header';
import { NoteDialog, NoteDialogData } from './note-dialog';
import {
  CUSTOMER_URL,
  MANAGE_RECALLS,
  ORDER_URL,
  PRODUCT_URL,
  QualityApi,
  Recall,
  RECALLS_URL,
  Resolution,
  STOCK_DOCUMENT_URL,
} from './quality-api';
import { QualityStatus } from './quality-status';

/** A recall: the stock it blocked, the customers who received the product, and closing it. */
@Component({
  imports: [
    DatePipe,
    DecimalPipe,
    MatButtonModule,
    MatTableModule,
    PageHeader,
    QualityStatus,
    RouterLink,
  ],
  selector: 'app-recall-detail',
  styles: `
    .section-title {
      margin: 0;
      font-size: 1rem;
    }
    .amount {
      text-align: end;
    }
  `,
  templateUrl: './recall-detail.html',
})
export class RecallDetail {
  private readonly api = inject(QualityApi);
  private readonly dialog = inject(MatDialog);

  /** From the address. */
  readonly id = input.required<string>();

  protected readonly crumbs = [{ label: 'Recalls', url: RECALLS_URL }];
  protected readonly productUrl = PRODUCT_URL;
  protected readonly orderUrl = ORDER_URL;
  protected readonly customerUrl = CUSTOMER_URL;
  protected readonly stockDocumentUrl = STOCK_DOCUMENT_URL;
  protected readonly userId = inject(AuthService).user()?.id;
  protected readonly mayManage = inject(AuthService).hasPermission(MANAGE_RECALLS);
  protected readonly recall = signal<Recall | undefined>(undefined);
  protected readonly stockColumns = ['warehouse', 'blocked', 'released', 'scrapped', 'document'];
  protected readonly dispatchColumns = ['customer', 'order', 'dispatch', 'date', 'quantity'];
  protected readonly state = new ActionState();

  constructor() {
    effect(() => {
      const id = this.id();
      untracked(() => void this.load(id));
    });
  }

  protected who(id: string | null): string {
    return id === this.userId ? 'you' : 'another user';
  }

  protected async close(recall: Recall, resolution: Resolution): Promise<void> {
    const scrap = resolution === 'SCRAP';
    const data: NoteDialogData = scrap
      ? {
          title: `Scrap the stock of ${recall.number}?`,
          message: `The blocked stock of ${recall.product.code} leaves stock for good, with a stock issue per warehouse. This cannot be undone.`,
          action: 'Scrap stock',
          noteRequired: true,
        }
      : {
          title: `Release the stock of ${recall.number}?`,
          message: `The blocked stock of ${recall.product.code} becomes available again.`,
          action: 'Release stock',
          noteRequired: false,
        };
    const dialog = this.dialog.open<NoteDialog, NoteDialogData, string>(NoteDialog, {
      data,
    });
    const note = await firstValueFrom(dialog.afterClosed());
    if (note === undefined) {
      return;
    }
    await this.state.run(async () =>
      this.recall.set(await this.api.closeRecall(recall.id, resolution, note)),
    );
  }

  private async load(id: string): Promise<void> {
    this.recall.set(undefined);
    await this.state.run(async () => this.recall.set(await this.api.recall(id)));
  }
}
