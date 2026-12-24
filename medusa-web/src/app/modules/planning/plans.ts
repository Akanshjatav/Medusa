import { DecimalPipe } from '@angular/common';
import { Component, effect, inject, input, OnInit, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatPaginatorModule } from '@angular/material/paginator';
import { FormControl } from '@angular/forms';
import { MatTableModule } from '@angular/material/table';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { ActionState } from '../../core/ui/action-state';
import { ChoiceField } from '../../core/ui/choice-field';
import { ConfirmDialog, ConfirmDialogData } from '../../core/ui/confirm-dialog';
import { listParams, toPage, toText } from '../../core/ui/list-query';
import { PageHeader } from '../../core/ui/page-header';
import { PlanDialog, PlanDialogData } from './plan-dialog';
import { MANAGE_PLANNING, Page, PlanningApi, PRODUCT_URL, StockPlan } from './planning-api';

/** The stock to keep per product and warehouse. Page and warehouse are in the address. */
@Component({
  imports: [
    DecimalPipe,
    MatButtonModule,
    MatFormFieldModule,
    MatPaginatorModule,
    ChoiceField,
    MatTableModule,
    PageHeader,
    RouterLink,
  ],
  selector: 'app-stock-plans',
  styles: `
    .filter {
      width: 16rem;
    }
    .amount {
      text-align: end;
    }
  `,
  template: `
    <app-page-header title="Stock plans">
      @if (mayManage) {
        <button matButton="filled" type="button" [disabled]="!firstWarehouse()" (click)="add()">
          Add plan
        </button>
      }
    </app-page-header>
    <section class="panel flush">
      <div class="toolbar">
        <app-choice-field
          class="filter"
          label="Warehouse"
          noun="warehouse"
          filter
          [control]="warehouseFilter"
          [source]="warehouses"
          (picked)="show({ warehouse: $event?.id ?? '' })"
        />
        @if (plans(); as plans) {
          <span>{{ plans.totalItems }} {{ plans.totalItems === 1 ? 'plan' : 'plans' }}</span>
        }
      </div>
      <p class="error" role="alert">{{ state.error() }}</p>
      @if (plans(); as plans) {
        <table mat-table [dataSource]="plans.items">
          <ng-container matColumnDef="product">
            <th mat-header-cell *matHeaderCellDef>Product</th>
            <td mat-cell *matCellDef="let plan">
              @if (plan.product.code) {
                <a class="record-link" [routerLink]="[productUrl, plan.product.id]"
                  >{{ plan.product.code }} · {{ plan.product.name }}</a
                >
              } @else {
                <span class="muted">A product that is no longer available</span>
              }
            </td>
          </ng-container>
          <ng-container matColumnDef="warehouse">
            <th mat-header-cell *matHeaderCellDef>Warehouse</th>
            <td mat-cell *matCellDef="let plan">{{ plan.warehouse.code }}</td>
          </ng-container>
          <ng-container matColumnDef="minimum">
            <th mat-header-cell *matHeaderCellDef class="amount">Minimum</th>
            <td mat-cell *matCellDef="let plan" class="amount">
              {{ plan.minimum | number: '1.0-4' }}
            </td>
          </ng-container>
          <ng-container matColumnDef="reorderPoint">
            <th mat-header-cell *matHeaderCellDef class="amount">Reorder point</th>
            <td mat-cell *matCellDef="let plan" class="amount">
              {{ plan.reorderPoint | number: '1.0-4' }}
            </td>
          </ng-container>
          <ng-container matColumnDef="maximum">
            <th mat-header-cell *matHeaderCellDef class="amount">Maximum</th>
            <td mat-cell *matCellDef="let plan" class="amount">
              {{ plan.maximum | number: '1.0-4' }} {{ plan.unit?.code }}
            </td>
          </ng-container>
          <ng-container matColumnDef="leadTime">
            <th mat-header-cell *matHeaderCellDef class="amount">Lead time</th>
            <td mat-cell *matCellDef="let plan" class="amount">
              {{ plan.leadTimeDays }} {{ plan.leadTimeDays === 1 ? 'day' : 'days' }}
            </td>
          </ng-container>
          <ng-container matColumnDef="actions">
            <th mat-header-cell *matHeaderCellDef></th>
            <td mat-cell *matCellDef="let plan">
              @if (mayManage) {
                <button matButton type="button" [disabled]="state.busy()" (click)="edit(plan)">
                  Edit
                </button>
                <button matButton type="button" [disabled]="state.busy()" (click)="remove(plan)">
                  Remove
                </button>
              }
            </td>
          </ng-container>
          <tr mat-header-row *matHeaderRowDef="columns"></tr>
          <tr mat-row *matRowDef="let row; columns: columns"></tr>
        </table>
        @if (!plans.totalItems) {
          <p class="empty">
            No stock plans yet. Add one to say how much of a product to keep in a warehouse.
          </p>
        }
        <mat-paginator
          aria-label="Pages of stock plans"
          hidePageSize
          [length]="plans.totalItems"
          [pageIndex]="plans.page"
          [pageSize]="plans.size"
          [disabled]="state.busy()"
          (page)="show({ page: $event.pageIndex })"
        />
      } @else if (state.busy()) {
        <p class="empty">Loading…</p>
      }
    </section>
  `,
})
export class StockPlans implements OnInit {
  private readonly api = inject(PlanningApi);
  private readonly dialog = inject(MatDialog);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  // From the address.
  readonly page = input(0, { transform: toPage });
  readonly warehouse = input('', { transform: toText });

  protected readonly productUrl = PRODUCT_URL;
  protected readonly mayManage = inject(AuthService).hasPermission(MANAGE_PLANNING);
  protected readonly columns = [
    'product',
    'warehouse',
    'minimum',
    'reorderPoint',
    'maximum',
    'leadTime',
    'actions',
  ];
  protected readonly warehouses = this.api.warehouses;
  protected readonly warehouseFilter = new FormControl('', { nonNullable: true });
  /** For a new plan when no warehouse is chosen; none means a plan can't be added yet. */
  protected readonly firstWarehouse = signal('');
  protected readonly plans = signal<Page<StockPlan> | undefined>(undefined);
  protected readonly state = new ActionState();
  private readonly options = new ActionState();

  constructor() {
    effect(() => {
      const page = this.page();
      const warehouse = this.warehouse();
      untracked(() => void this.load(page, warehouse));
    });
    effect(() => this.warehouseFilter.setValue(this.warehouse()));
  }

  ngOnInit(): void {
    void this.options.run(async () =>
      this.firstWarehouse.set((await this.api.warehouses.find('')).items[0]?.id ?? ''),
    );
  }

  protected async add(): Promise<void> {
    const data: PlanDialogData = {
      warehouseId: this.warehouse() || this.firstWarehouse(),
    };
    await this.open(data);
  }

  protected async edit(plan: StockPlan): Promise<void> {
    await this.open({ warehouseId: plan.warehouse.id, plan });
  }

  protected async remove(plan: StockPlan): Promise<void> {
    const data: ConfirmDialogData = {
      title: `Remove the stock plan of ${plan.product.code ?? 'this product'}?`,
      message: `It is no longer reordered in ${plan.warehouse.code}. Its stock does not change.`,
      action: 'Remove',
    };
    const dialog = this.dialog.open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, {
      data,
    });
    if ((await firstValueFrom(dialog.afterClosed())) !== true) {
      return;
    }
    const done = await this.state.run(() =>
      this.api.removePlan(plan.warehouse.id, plan.product.id),
    );
    if (done) {
      await this.load(this.page(), this.warehouse());
    }
  }

  protected show(change: Record<string, string | number>): void {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: listParams(change),
      queryParamsHandling: 'merge',
    });
  }

  private async open(data: PlanDialogData): Promise<void> {
    const dialog = this.dialog.open<PlanDialog, PlanDialogData, StockPlan>(PlanDialog, { data });
    if (await firstValueFrom(dialog.afterClosed())) {
      await this.load(this.page(), this.warehouse());
    }
  }

  private async load(page: number, warehouse: string): Promise<void> {
    await this.state.run(async () => this.plans.set(await this.api.plans(page, 20, warehouse)));
  }
}
