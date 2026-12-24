import { DecimalPipe } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTableModule } from '@angular/material/table';
import { PageHeader } from '../../core/ui/page-header';
import { ReportPage } from './report-page';
import { Option, ReportsApi, SalesReport, thisMonth } from './reports-api';

/** Quantities ordered, dispatched and returned over a period, by customer or by product. */
@Component({
  imports: [
    DecimalPipe,
    MatButtonModule,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatTableModule,
    PageHeader,
  ],
  selector: 'app-sales-report',
  styleUrl: './report.scss',
  template: `
    <app-page-header title="Sales quantities">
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
        <mat-button-toggle-group
          aria-label="Group by"
          [value]="page.query()['by']"
          (change)="page.set({ by: $event.value })"
        >
          <mat-button-toggle value="CUSTOMER">By customer</mat-button-toggle>
          <mat-button-toggle value="PRODUCT">By product</mat-button-toggle>
        </mat-button-toggle-group>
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
          <mat-label>Customer</mat-label>
          <mat-select value="" (selectionChange)="page.set({ customerId: $event.value })">
            <mat-option value="">All customers</mat-option>
            @for (option of customers(); track option.id) {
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
          <span class="muted"
            >In each product's base unit. Ordered counts orders confirmed in the period; dispatched
            and returned count what was posted in it.</span
          >
          @if (report.totalRows > report.rows.length) {
            <span class="muted">Showing the first {{ report.rows.length }}. The CSV has all.</span>
          }
        </div>
        @if (report.rows.length) {
          <div class="table">
            <table mat-table [dataSource]="report.rows">
              <ng-container matColumnDef="customer">
                <th mat-header-cell *matHeaderCellDef>Customer</th>
                <td mat-cell *matCellDef="let row">
                  <strong>{{ row.customerCode }}</strong> · {{ row.customerName }}
                </td>
              </ng-container>
              <ng-container matColumnDef="product">
                <th mat-header-cell *matHeaderCellDef>Product</th>
                <td mat-cell *matCellDef="let row">
                  @if (row.productCode) {
                    <strong>{{ row.productCode }}</strong> · {{ row.productName }}
                  } @else {
                    <span class="muted">Not readable now</span>
                  }
                </td>
              </ng-container>
              <ng-container matColumnDef="ordered">
                <th mat-header-cell *matHeaderCellDef class="amount">Ordered</th>
                <td mat-cell *matCellDef="let row" class="amount">
                  {{ row.ordered | number: '1.0-4' }} <span class="muted">{{ row.unitCode }}</span>
                </td>
              </ng-container>
              <ng-container matColumnDef="dispatched">
                <th mat-header-cell *matHeaderCellDef class="amount">Dispatched</th>
                <td mat-cell *matCellDef="let row" class="amount">
                  {{ row.dispatched | number: '1.0-4' }}
                </td>
              </ng-container>
              <ng-container matColumnDef="returned">
                <th mat-header-cell *matHeaderCellDef class="amount">Returned</th>
                <td mat-cell *matCellDef="let row" class="amount">
                  {{ row.returned | number: '1.0-4' }}
                </td>
              </ng-container>
              <tr mat-header-row *matHeaderRowDef="columns(report)"></tr>
              <tr mat-row *matRowDef="let row; columns: columns(report)"></tr>
            </table>
          </div>
        } @else {
          <p class="empty">No sales in this period.</p>
        }
      } @else if (page.state.busy()) {
        <p class="empty">Loading…</p>
      }
    </section>
  `,
})
export class SalesReportPage implements OnInit {
  private readonly api = inject(ReportsApi);

  protected readonly page = new ReportPage<SalesReport>(
    (query) => this.api.sales(query),
    (query) => this.api.csv('sales', query),
    { ...thisMonth(), by: 'CUSTOMER' },
  );
  protected readonly customers = signal<readonly Option[]>([]);
  protected readonly products = signal<readonly Option[]>([]);

  ngOnInit(): void {
    void this.page.refresh();
    void this.api.options('customers').then((options) => this.customers.set(options));
    void this.api.options('products').then((options) => this.products.set(options));
  }

  protected columns(report: SalesReport): string[] {
    const columns = ['product', 'ordered', 'dispatched', 'returned'];
    return report.by === 'CUSTOMER' ? ['customer', ...columns] : columns;
  }

  protected date(key: 'from' | 'to', event: Event): void {
    const value = (event.target as HTMLInputElement).value;
    if (value) {
      this.page.set({ [key]: value });
    }
  }
}
