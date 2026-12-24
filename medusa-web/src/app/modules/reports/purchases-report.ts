import { DecimalPipe } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTableModule } from '@angular/material/table';
import { PageHeader } from '../../core/ui/page-header';
import { ReportPage } from './report-page';
import { money, Option, ReportsApi, SpendReport, thisMonth } from './reports-api';

/** What was received from each supplier over a period, at the order prices. */
@Component({
  imports: [
    DecimalPipe,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatTableModule,
    PageHeader,
  ],
  selector: 'app-purchases-report',
  styleUrl: './report.scss',
  template: `
    <app-page-header title="Purchase spend">
      <button
        matButton="outlined"
        type="button"
        [disabled]="page.downloading.busy() || !page.report()?.totalRows"
        (click)="page.csv()"
      >
        Download CSV
      </button>
    </app-page-header>
    <section class="panel flush">
      <div class="toolbar filters">
        <mat-form-field appearance="outline" subscriptSizing="dynamic" class="date">
          <mat-label>From</mat-label>
          <input
            matInput
            type="date"
            [value]="page.query()['from']"
            (change)="date('from', $event)"
          />
        </mat-form-field>
        <mat-form-field appearance="outline" subscriptSizing="dynamic" class="date">
          <mat-label>To</mat-label>
          <input matInput type="date" [value]="page.query()['to']" (change)="date('to', $event)" />
        </mat-form-field>
        <mat-form-field appearance="outline" subscriptSizing="dynamic">
          <mat-label>Supplier</mat-label>
          <mat-select value="" (selectionChange)="page.set({ supplierId: $event.value })">
            <mat-option value="">All suppliers</mat-option>
            @for (option of suppliers(); track option.id) {
              <mat-option [value]="option.id">{{ option.code }} · {{ option.name }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
      </div>
      <p class="error" role="alert">{{ page.state.error() || page.downloading.error() }}</p>
      @if (page.report(); as report) {
        <div class="summary">
          <span
            >Received: <strong>{{ money(report.totals) || 'nothing' }}</strong></span
          >
          <span class="muted"
            >Goods receipts posted in the period, at the purchase order prices.</span
          >
        </div>
        @if (report.rows.length) {
          <div class="table">
            <table mat-table [dataSource]="report.rows">
              <ng-container matColumnDef="supplier">
                <th mat-header-cell *matHeaderCellDef>Supplier</th>
                <td mat-cell *matCellDef="let row">
                  @if (row.supplierCode) {
                    <strong>{{ row.supplierCode }}</strong> · {{ row.supplierName }}
                  } @else {
                    <span class="muted">Not readable now</span>
                  }
                </td>
              </ng-container>
              <ng-container matColumnDef="receipts">
                <th mat-header-cell *matHeaderCellDef class="amount">Goods receipts</th>
                <td mat-cell *matCellDef="let row" class="amount">{{ row.receipts }}</td>
              </ng-container>
              <ng-container matColumnDef="value">
                <th mat-header-cell *matHeaderCellDef class="amount">Value received</th>
                <td mat-cell *matCellDef="let row" class="amount">
                  {{ row.currency }} {{ row.value | number: '1.2-2' }}
                  @if (row.unpricedLines) {
                    <div class="reference">
                      {{ row.unpricedLines }}
                      {{ row.unpricedLines === 1 ? 'line' : 'lines' }} without a price
                    </div>
                  }
                </td>
              </ng-container>
              <tr mat-header-row *matHeaderRowDef="columns"></tr>
              <tr mat-row *matRowDef="let row; columns: columns"></tr>
            </table>
          </div>
        } @else {
          <p class="empty">Nothing was received in this period.</p>
        }
      } @else if (page.state.busy()) {
        <p class="empty">Loading…</p>
      }
    </section>
  `,
})
export class PurchasesReportPage implements OnInit {
  private readonly api = inject(ReportsApi);

  protected readonly page = new ReportPage<SpendReport>(
    (query) => this.api.purchases(query),
    (query) => this.api.csv('purchases', query),
    thisMonth(),
  );
  protected readonly columns = ['supplier', 'receipts', 'value'];
  protected readonly suppliers = signal<readonly Option[]>([]);
  protected readonly money = money;

  ngOnInit(): void {
    void this.page.refresh();
    void this.api.options('suppliers').then((options) => this.suppliers.set(options));
  }

  protected date(key: 'from' | 'to', event: Event): void {
    const value = (event.target as HTMLInputElement).value;
    if (value) {
      this.page.set({ [key]: value });
    }
  }
}
