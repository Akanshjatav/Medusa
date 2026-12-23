import { DatePipe } from '@angular/common';
import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatTableModule } from '@angular/material/table';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { ActionState } from '../../core/ui/action-state';
import { ConfirmDialog, ConfirmDialogData } from '../../core/ui/confirm-dialog';
import { listParams, toPage } from '../../core/ui/list-query';
import { PageHeader } from '../../core/ui/page-header';
import { MANAGE_RULES, Page, PRODUCT_URL, ProductRule, QualityApi } from './quality-api';
import { RuleDialog } from './rule-dialog';

/** The products whose goods receipts are held for inspection, last changed first. */
@Component({
  imports: [DatePipe, MatButtonModule, MatPaginatorModule, MatTableModule, PageHeader, RouterLink],
  selector: 'app-inspection-rules',
  template: `
    <app-page-header title="Inspected on receipt">
      @if (mayManage) {
        <button matButton="filled" type="button" (click)="add()">Add product</button>
      }
    </app-page-header>
    <section class="panel flush">
      <p class="muted intro">
        Goods of these products are held for inspection when a goods receipt is posted. Customer
        returns are always inspected.
      </p>
      <p class="error" role="alert">{{ state.error() }}</p>
      @if (rules(); as rules) {
        <table mat-table [dataSource]="rules.items">
          <ng-container matColumnDef="product">
            <th mat-header-cell *matHeaderCellDef>Product</th>
            <td mat-cell *matCellDef="let rule">
              @if (rule.product.code) {
                <a class="record-link" [routerLink]="[productUrl, rule.product.id]"
                  >{{ rule.product.code }} · {{ rule.product.name }}</a
                >
              } @else {
                <span class="muted">A product that is no longer available</span>
              }
            </td>
          </ng-container>
          <ng-container matColumnDef="note">
            <th mat-header-cell *matHeaderCellDef>What to check</th>
            <td mat-cell *matCellDef="let rule">{{ rule.note }}</td>
          </ng-container>
          <ng-container matColumnDef="updatedAt">
            <th mat-header-cell *matHeaderCellDef>Changed</th>
            <td mat-cell *matCellDef="let rule">{{ rule.updatedAt | date: 'mediumDate' }}</td>
          </ng-container>
          <ng-container matColumnDef="actions">
            <th mat-header-cell *matHeaderCellDef></th>
            <td mat-cell *matCellDef="let rule">
              @if (mayManage) {
                <button matButton type="button" [disabled]="state.busy()" (click)="stop(rule)">
                  Stop inspecting
                </button>
              }
            </td>
          </ng-container>
          <tr mat-header-row *matHeaderRowDef="columns"></tr>
          <tr mat-row *matRowDef="let row; columns: columns"></tr>
        </table>
        @if (!rules.totalItems) {
          <p class="empty">No product is inspected on receipt.</p>
        }
        <mat-paginator
          aria-label="Pages of products inspected on receipt"
          hidePageSize
          [length]="rules.totalItems"
          [pageIndex]="rules.page"
          [pageSize]="rules.size"
          [disabled]="state.busy()"
          (page)="show($event.pageIndex)"
        />
      } @else if (state.busy()) {
        <p class="empty">Loading…</p>
      }
    </section>
  `,
  styles: `
    .intro {
      margin: 0;
      padding: 1rem 1rem 0;
    }
  `,
})
export class InspectionRules {
  private readonly api = inject(QualityApi);
  private readonly dialog = inject(MatDialog);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  /** From the address. */
  readonly page = input(0, { transform: toPage });

  protected readonly productUrl = PRODUCT_URL;
  protected readonly mayManage = inject(AuthService).hasPermission(MANAGE_RULES);
  protected readonly columns = ['product', 'note', 'updatedAt', 'actions'];
  protected readonly rules = signal<Page<ProductRule> | undefined>(undefined);
  protected readonly state = new ActionState();

  constructor() {
    effect(() => {
      const page = this.page();
      untracked(() => void this.load(page));
    });
  }

  protected async add(): Promise<void> {
    const saved = await firstValueFrom(this.dialog.open(RuleDialog).afterClosed());
    if (saved) {
      await this.load(this.page());
    }
  }

  protected async stop(rule: ProductRule): Promise<void> {
    const data: ConfirmDialogData = {
      title: `Stop inspecting ${rule.product.code ?? 'this product'}?`,
      message:
        'Its next goods receipts go straight into available stock. Inspections already open stay.',
      action: 'Stop inspecting',
    };
    const dialog = this.dialog.open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, {
      data,
    });
    if ((await firstValueFrom(dialog.afterClosed())) !== true) {
      return;
    }
    const done = await this.state.run(async () => {
      await this.api.setRule(rule.product.id, false, null);
    });
    if (done) {
      await this.load(this.page());
    }
  }

  protected show(page: number): void {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: listParams({ page }),
      queryParamsHandling: 'merge',
    });
  }

  private async load(page: number): Promise<void> {
    await this.state.run(async () => this.rules.set(await this.api.rules(page, 20)));
  }
}
