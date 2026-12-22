import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { MatTableModule } from '@angular/material/table';
import { RouterLink } from '@angular/router';
import { ActionState } from '../../core/ui/action-state';
import { SuppliedProduct, SupplierApi, SUPPLIERS_URL } from './supplier-api';

/** The suppliers of a product, shown on Inventory's product page through the "inventory.product" slot. */
@Component({
  imports: [MatTableModule, RouterLink],
  selector: 'app-product-suppliers',
  styles: `
    h2 {
      margin: 0;
      font-size: 1rem;
    }
  `,
  template: `
    <section class="panel flush">
      <div class="toolbar">
        <h2>Suppliers ({{ suppliers().length }})</h2>
      </div>
      <p class="error" role="alert">{{ state.error() }}</p>
      @if (suppliers().length) {
        <table mat-table [dataSource]="suppliers()">
          <ng-container matColumnDef="supplier">
            <th mat-header-cell *matHeaderCellDef>Supplier</th>
            <td mat-cell *matCellDef="let row">
              <a class="record-link" [routerLink]="[url, row.supplier.id]"
                >{{ row.supplier.code }} · {{ row.supplier.name }}</a
              >
              @if (!row.supplier.active) {
                <span class="muted"> (inactive)</span>
              }
            </td>
          </ng-container>
          <ng-container matColumnDef="leadTime">
            <th mat-header-cell *matHeaderCellDef>Lead time</th>
            <td mat-cell *matCellDef="let row">
              @if (row.leadTimeDays !== null) {
                {{ row.leadTimeDays }} {{ row.leadTimeDays === 1 ? 'day' : 'days' }}
              }
            </td>
          </ng-container>
          <ng-container matColumnDef="code">
            <th mat-header-cell *matHeaderCellDef>Supplier's code</th>
            <td mat-cell *matCellDef="let row">{{ row.supplierProductCode }}</td>
          </ng-container>
          <ng-container matColumnDef="unit">
            <th mat-header-cell *matHeaderCellDef>Bought in</th>
            <td mat-cell *matCellDef="let row">{{ row.purchaseUnit?.code ?? 'Base unit' }}</td>
          </ng-container>
          <tr mat-header-row *matHeaderRowDef="columns"></tr>
          <tr mat-row *matRowDef="let row; columns: columns"></tr>
        </table>
      } @else if (!state.busy()) {
        <p class="empty">No supplier sells this product yet. Add it on a supplier's page.</p>
      }
    </section>
  `,
})
export class ProductSuppliers {
  private readonly api = inject(SupplierApi);

  /** The product's ID. */
  readonly recordId = input.required<string>();

  protected readonly url = SUPPLIERS_URL;
  protected readonly columns = ['supplier', 'leadTime', 'code', 'unit'];
  protected readonly suppliers = signal<readonly SuppliedProduct[]>([]);
  protected readonly state = new ActionState();

  constructor() {
    effect(() => {
      const id = this.recordId();
      untracked(
        () => void this.state.run(async () => this.suppliers.set(await this.api.suppliersOf(id))),
      );
    });
  }
}
