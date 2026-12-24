import { DecimalPipe } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { MatTableModule } from '@angular/material/table';
import { PageHeader } from '../../core/ui/page-header';
import { ReportPage } from './report-page';
import { money, Option, ReportsApi, StockReport } from './reports-api';

/** Stock on hand now, per product and warehouse, valued at the average price paid. */
@Component({
  imports: [
    DecimalPipe,
    MatButtonModule,
    MatFormFieldModule,
    MatSelectModule,
    MatTableModule,
    PageHeader,
  ],
  selector: 'app-stock-report',
  styleUrl: './report.scss',
  template: `
    <app-page-header title="Stock on hand">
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
          <span>{{ report.totalRows }} {{ report.totalRows === 1 ? 'row' : 'rows' }}</span>
          @if (report.valued) {
            <span>
              Value: <strong>{{ money(report.totals) || 'none' }}</strong>
            </span>
            @if (report.unpriced) {
              <span class="muted">{{ report.unpriced }} without a price</span>
            }
          } @else {
            <span class="muted">No values: the Procurement module is switched off.</span>
          }
          @if (report.totalRows > report.rows.length) {
            <span class="muted">Showing the first {{ report.rows.length }}. The CSV has all.</span>
          }
        </div>
        @if (report.rows.length) {
          <div class="table">
            <table mat-table [dataSource]="report.rows">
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
              <ng-container matColumnDef="onHand">
                <th mat-header-cell *matHeaderCellDef class="amount">On hand</th>
                <td mat-cell *matCellDef="let row" class="amount">
                  {{ row.onHand | number: '1.0-4' }} <span class="muted">{{ row.unitCode }}</span>
                </td>
              </ng-container>
              <ng-container matColumnDef="reserved">
                <th mat-header-cell *matHeaderCellDef class="amount">Reserved</th>
                <td mat-cell *matCellDef="let row" class="amount">
                  {{ row.reserved | number: '1.0-4' }}
                </td>
              </ng-container>
              <ng-container matColumnDef="held">
                <th mat-header-cell *matHeaderCellDef class="amount">Held</th>
                <td mat-cell *matCellDef="let row" class="amount">
                  {{ row.inspection + row.blocked | number: '1.0-4' }}
                </td>
              </ng-container>
              <ng-container matColumnDef="available">
                <th mat-header-cell *matHeaderCellDef class="amount">Available</th>
                <td mat-cell *matCellDef="let row" class="amount">
                  {{ row.available | number: '1.0-4' }}
                </td>
              </ng-container>
              <ng-container matColumnDef="price">
                <th mat-header-cell *matHeaderCellDef class="amount">Average price</th>
                <td mat-cell *matCellDef="let row" class="amount">
                  @for (value of row.values; track value.currency) {
                    <div>{{ value.currency }} {{ value.unitPrice | number: '1.2-4' }}</div>
                  } @empty {
                    <span class="muted">No price</span>
                  }
                </td>
              </ng-container>
              <ng-container matColumnDef="value">
                <th mat-header-cell *matHeaderCellDef class="amount">Value</th>
                <td mat-cell *matCellDef="let row" class="amount">
                  @for (value of row.values; track value.currency) {
                    <div>{{ value.currency }} {{ value.value | number: '1.2-2' }}</div>
                  }
                </td>
              </ng-container>
              <tr mat-header-row *matHeaderRowDef="columns(report)"></tr>
              <tr mat-row *matRowDef="let row; columns: columns(report)"></tr>
            </table>
          </div>
        } @else {
          <p class="empty">No stock on hand.</p>
        }
      } @else if (page.state.busy()) {
        <p class="empty">Loading…</p>
      }
    </section>
  `,
})
export class StockReportPage implements OnInit {
  private readonly api = inject(ReportsApi);

  protected readonly page = new ReportPage<StockReport>(
    (query) => this.api.stock(query),
    (query) => this.api.csv('stock', query),
  );
  protected readonly warehouses = signal<readonly Option[]>([]);
  protected readonly products = signal<readonly Option[]>([]);
  protected readonly money = money;

  ngOnInit(): void {
    void this.page.refresh();
    void this.api.options('warehouses').then((options) => this.warehouses.set(options));
    void this.api.options('products').then((options) => this.products.set(options));
  }

  protected columns(report: StockReport): string[] {
    const columns = ['product', 'warehouse', 'onHand', 'reserved', 'held', 'available'];
    return report.valued ? [...columns, 'price', 'value'] : columns;
  }
}
