import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTableModule } from '@angular/material/table';
import { PageHeader } from '../../core/ui/page-header';
import { ReportPage } from './report-page';
import { MovementReport, Option, ReportsApi, thisMonth } from './reports-api';

/** Posted stock movements over a period, with the balance after each. */
@Component({
  imports: [
    DatePipe,
    DecimalPipe,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatTableModule,
    PageHeader,
  ],
  selector: 'app-movements-report',
  styleUrl: './report.scss',
  template: `
    <app-page-header title="Stock movements">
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
          <mat-label>Warehouse</mat-label>
          <mat-select value="" (selectionChange)="page.set({ warehouseId: $event.value })">
            <mat-option value="">All warehouses</mat-option>
            @for (option of warehouses(); track option.id) {
              <mat-option [value]="option.id">{{ option.code }} · {{ option.name }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
        <mat-form-field appearance="outline" subscriptSizing="dynamic">
          <mat-label>Product</mat-label>
          <mat-select value="" (selectionChange)="page.set({ productId: $event.value })">
            <mat-option value="">All products</mat-option>
            @for (option of products(); track option.id) {
              <mat-option [value]="option.id">{{ option.code }} · {{ option.name }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
      </div>
      <p class="error" role="alert">{{ page.state.error() || page.downloading.error() }}</p>
      @if (page.report(); as report) {
        <div class="summary">
          <span
            >{{ report.totalRows }} {{ report.totalRows === 1 ? 'movement' : 'movements' }}</span
          >
          @if (report.totalIn !== null) {
            <span
              >In: <strong>{{ report.totalIn | number: '1.0-4' }}</strong></span
            >
            <span
              >Out: <strong>{{ report.totalOut | number: '1.0-4' }}</strong></span
            >
          } @else {
            <span class="muted">Choose a product to see totals in and out.</span>
          }
          @if (report.totalRows > report.rows.length) {
            <span class="muted">Showing the first {{ report.rows.length }}. The CSV has all.</span>
          }
        </div>
        @if (report.rows.length) {
          <div class="table">
            <table mat-table [dataSource]="report.rows">
              <ng-container matColumnDef="date">
                <th mat-header-cell *matHeaderCellDef>Date</th>
                <td mat-cell *matCellDef="let row">{{ row.postingDate | date: 'mediumDate' }}</td>
              </ng-container>
              <ng-container matColumnDef="kind">
                <th mat-header-cell *matHeaderCellDef>Kind</th>
                <td mat-cell *matCellDef="let row">
                  {{ row.kind }}
                  @if (row.reference) {
                    <div class="reference">{{ row.reference }}</div>
                  }
                </td>
              </ng-container>
              <ng-container matColumnDef="product">
                <th mat-header-cell *matHeaderCellDef>Product</th>
                <td mat-cell *matCellDef="let row">
                  <strong>{{ row.productCode }}</strong> · {{ row.productName }}
                </td>
              </ng-container>
              <ng-container matColumnDef="warehouse">
                <th mat-header-cell *matHeaderCellDef>Warehouse</th>
                <td mat-cell *matCellDef="let row">{{ row.warehouseCode ?? '—' }}</td>
              </ng-container>
              <ng-container matColumnDef="quantity">
                <th mat-header-cell *matHeaderCellDef class="amount">Quantity</th>
                <td mat-cell *matCellDef="let row" class="amount">
                  {{ row.quantity > 0 ? '+' : '' }}{{ row.quantity | number: '1.0-4' }}
                  <span class="muted">{{ row.unitCode }}</span>
                </td>
              </ng-container>
              <ng-container matColumnDef="balance">
                <th mat-header-cell *matHeaderCellDef class="amount">Balance after</th>
                <td mat-cell *matCellDef="let row" class="amount">
                  {{ row.balanceAfter | number: '1.0-4' }}
                </td>
              </ng-container>
              <tr mat-header-row *matHeaderRowDef="columns"></tr>
              <tr mat-row *matRowDef="let row; columns: columns"></tr>
            </table>
          </div>
        } @else {
          <p class="empty">No movements in this period.</p>
        }
      } @else if (page.state.busy()) {
        <p class="empty">Loading…</p>
      }
    </section>
  `,
})
export class MovementsReportPage implements OnInit {
  private readonly api = inject(ReportsApi);

  protected readonly page = new ReportPage<MovementReport>(
    (query) => this.api.movements(query),
    (query) => this.api.csv('movements', query),
    thisMonth(),
  );
  protected readonly columns = ['date', 'kind', 'product', 'warehouse', 'quantity', 'balance'];
  protected readonly warehouses = signal<readonly Option[]>([]);
  protected readonly products = signal<readonly Option[]>([]);

  ngOnInit(): void {
    void this.page.refresh();
    void this.api.options('warehouses').then((options) => this.warehouses.set(options));
    void this.api.options('products').then((options) => this.products.set(options));
  }

  protected date(key: 'from' | 'to', event: Event): void {
    const value = (event.target as HTMLInputElement).value;
    if (value) {
      this.page.set({ [key]: value });
    }
  }
}
