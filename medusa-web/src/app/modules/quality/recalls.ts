import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatSelectModule } from '@angular/material/select';
import { MatTableModule } from '@angular/material/table';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { ActionState } from '../../core/ui/action-state';
import { listParams, toPage, toSort } from '../../core/ui/list-query';
import { PageHeader } from '../../core/ui/page-header';
import {
  MANAGE_RECALLS,
  Page,
  QualityApi,
  RECALL_STATUSES,
  RecallListItem,
  RECALLS_URL,
} from './quality-api';
import { QualityStatus, statusLabel } from './quality-status';

/** Lists the recalls, newest first. Page and filter are in the address. */
@Component({
  imports: [
    DatePipe,
    DecimalPipe,
    MatButtonModule,
    MatFormFieldModule,
    MatPaginatorModule,
    MatSelectModule,
    MatTableModule,
    PageHeader,
    QualityStatus,
    RouterLink,
  ],
  selector: 'app-recalls',
  styles: `
    .filter {
      width: 14rem;
    }
    .amount {
      text-align: end;
    }
  `,
  template: `
    <app-page-header title="Recalls">
      @if (mayManage) {
        <a matButton="filled" [routerLink]="[url, 'new']">New recall</a>
      }
    </app-page-header>
    <section class="panel flush">
      <div class="toolbar">
        <mat-form-field appearance="outline" class="filter" subscriptSizing="dynamic">
          <mat-label>Status</mat-label>
          <mat-select [value]="status() ?? ''" (selectionChange)="show({ status: $event.value })">
            <mat-option value="">All statuses</mat-option>
            @for (option of statuses; track option) {
              <mat-option [value]="option">{{ label(option) }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
        @if (recalls(); as recalls) {
          <span
            >{{ recalls.totalItems }} {{ recalls.totalItems === 1 ? 'recall' : 'recalls' }}</span
          >
        }
      </div>
      <p class="error" role="alert">{{ state.error() }}</p>
      @if (recalls(); as recalls) {
        <table mat-table [dataSource]="recalls.items">
          <ng-container matColumnDef="number">
            <th mat-header-cell *matHeaderCellDef>Number</th>
            <td mat-cell *matCellDef="let recall">
              <a class="record-link" [routerLink]="[url, recall.id]">{{ recall.number }}</a>
            </td>
          </ng-container>
          <ng-container matColumnDef="status">
            <th mat-header-cell *matHeaderCellDef>Status</th>
            <td mat-cell *matCellDef="let recall"><app-quality-status [of]="recall.status" /></td>
          </ng-container>
          <ng-container matColumnDef="product">
            <th mat-header-cell *matHeaderCellDef>Product</th>
            <td mat-cell *matCellDef="let recall">
              {{ recall.product.code }} · {{ recall.product.name }}
            </td>
          </ng-container>
          <ng-container matColumnDef="dispatched">
            <th mat-header-cell *matHeaderCellDef>Dispatched</th>
            <td mat-cell *matCellDef="let recall">
              {{ recall.dispatchedFrom | date: 'mediumDate' }} to
              {{ recall.dispatchedTo | date: 'mediumDate' }}
            </td>
          </ng-container>
          <ng-container matColumnDef="blocked">
            <th mat-header-cell *matHeaderCellDef class="amount">Blocked</th>
            <td mat-cell *matCellDef="let recall" class="amount">
              {{ recall.blocked | number: '1.0-4' }}
            </td>
          </ng-container>
          <ng-container matColumnDef="reason">
            <th mat-header-cell *matHeaderCellDef>Reason</th>
            <td mat-cell *matCellDef="let recall">{{ recall.reason }}</td>
          </ng-container>
          <tr mat-header-row *matHeaderRowDef="columns"></tr>
          <tr
            mat-row
            *matRowDef="let row; columns: columns"
            class="open-row"
            (click)="open(row)"
          ></tr>
        </table>
        @if (!recalls.totalItems) {
          <p class="empty">
            {{ status() ? 'No recalls have this status.' : 'There are no recalls.' }}
          </p>
        }
        <mat-paginator
          aria-label="Pages of recalls"
          hidePageSize
          [length]="recalls.totalItems"
          [pageIndex]="recalls.page"
          [pageSize]="recalls.size"
          [disabled]="state.busy()"
          (page)="show({ page: $event.pageIndex })"
        />
      } @else if (state.busy()) {
        <p class="empty">Loading…</p>
      }
    </section>
  `,
})
export class Recalls {
  private readonly api = inject(QualityApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  // From the address.
  readonly page = input(0, { transform: toPage });
  readonly status = input(undefined, { transform: toSort(RECALL_STATUSES) });

  protected readonly url = RECALLS_URL;
  protected readonly statuses = RECALL_STATUSES;
  protected readonly label = statusLabel;
  protected readonly mayManage = inject(AuthService).hasPermission(MANAGE_RECALLS);
  protected readonly columns = ['number', 'status', 'product', 'dispatched', 'blocked', 'reason'];
  protected readonly recalls = signal<Page<RecallListItem> | undefined>(undefined);
  protected readonly state = new ActionState();

  constructor() {
    effect(() => {
      const page = this.page();
      const status = this.status();
      untracked(
        () =>
          void this.state.run(async () =>
            this.recalls.set(await this.api.recalls(page, 20, status)),
          ),
      );
    });
  }

  protected open(recall: RecallListItem): void {
    void this.router.navigate([RECALLS_URL, recall.id]);
  }

  protected show(change: Record<string, string | number>): void {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: listParams(change),
      queryParamsHandling: 'merge',
    });
  }
}
