import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatSelectModule } from '@angular/material/select';
import { MatTableModule } from '@angular/material/table';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { ActionState } from '../../core/ui/action-state';
import { describeCondition } from '../../core/ui/condition-editor';
import { listParams, toPage } from '../../core/ui/list-query';
import { PageHeader } from '../../core/ui/page-header';
import { MANAGE_RULES, Page, Rule, RulePoint, RULES_URL, RulesApi } from './rules-api';

/** The organization's business rules, by point and priority. */
@Component({
  imports: [
    MatButtonModule,
    MatFormFieldModule,
    MatPaginatorModule,
    MatSelectModule,
    MatTableModule,
    PageHeader,
    RouterLink,
  ],
  selector: 'app-business-rules',
  template: `
    <app-page-header title="Business rules">
      @if (mayManage) {
        <a matButton="filled" [routerLink]="[rulesUrl, 'new']">New rule</a>
      }
    </app-page-header>
    <section class="panel flush">
      <div class="toolbar filters">
        <mat-form-field appearance="outline" subscriptSizing="dynamic">
          <mat-label>Point</mat-label>
          <mat-select
            [value]="point() ?? ''"
            (selectionChange)="filter($event.value || null, active())"
          >
            <mat-option value="">All points</mat-option>
            @for (one of points(); track one.key) {
              <mat-option [value]="one.key">{{ one.name }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
        <mat-form-field appearance="outline" subscriptSizing="dynamic">
          <mat-label>State</mat-label>
          <mat-select
            [value]="active() ?? ''"
            (selectionChange)="filter(point(), $event.value || null)"
          >
            <mat-option value="">On and off</mat-option>
            <mat-option value="true">On</mat-option>
            <mat-option value="false">Off</mat-option>
          </mat-select>
        </mat-form-field>
      </div>
      <p class="muted intro">
        Rules come on top of each module's own checks, which always apply. Active rules at a point
        are checked in priority order, 1 first.
      </p>
      <p class="error" role="alert">{{ state.error() }}</p>
      @if (rules(); as rules) {
        <table mat-table [dataSource]="rules.items">
          <ng-container matColumnDef="name">
            <th mat-header-cell *matHeaderCellDef>Rule</th>
            <td mat-cell *matCellDef="let rule">
              <a class="record-link" [routerLink]="[rulesUrl, rule.id]">{{ rule.name }}</a>
              <div class="muted">When {{ describe(rule) }}</div>
            </td>
          </ng-container>
          <ng-container matColumnDef="point">
            <th mat-header-cell *matHeaderCellDef>Point</th>
            <td mat-cell *matCellDef="let rule">
              {{ rule.pointName }}
              @if (!rule.pointAvailable) {
                <div class="muted">Its module is switched off</div>
              }
            </td>
          </ng-container>
          <ng-container matColumnDef="priority">
            <th mat-header-cell *matHeaderCellDef class="amount">Priority</th>
            <td mat-cell *matCellDef="let rule" class="amount">{{ rule.priority }}</td>
          </ng-container>
          <ng-container matColumnDef="does">
            <th mat-header-cell *matHeaderCellDef>Does</th>
            <td mat-cell *matCellDef="let rule">
              {{ rule.action === 'REFUSE' ? 'Refuses' : 'Needs the role ' + rule.role }}
            </td>
          </ng-container>
          <ng-container matColumnDef="state">
            <th mat-header-cell *matHeaderCellDef>State</th>
            <td mat-cell *matCellDef="let rule">
              <span class="chip" [class.good]="rule.active">{{ rule.active ? 'On' : 'Off' }}</span>
            </td>
          </ng-container>
          <tr mat-header-row *matHeaderRowDef="columns"></tr>
          <tr mat-row *matRowDef="let row; columns: columns"></tr>
        </table>
        @if (!rules.totalItems) {
          <p class="empty">No business rule{{ point() || active() ? ' matches' : ' yet' }}.</p>
        }
        <mat-paginator
          aria-label="Pages of business rules"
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
      padding: 0 1rem;
    }
  `,
})
export class BusinessRules {
  private readonly api = inject(RulesApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  /** From the address. */
  readonly page = input(0, { transform: toPage });
  readonly point = input<string | null>(null);
  readonly active = input<string | null>(null);

  protected readonly rulesUrl = RULES_URL;
  protected readonly mayManage = inject(AuthService).hasPermission(MANAGE_RULES);
  protected readonly columns = ['name', 'point', 'priority', 'does', 'state'];
  protected readonly rules = signal<Page<Rule> | undefined>(undefined);
  protected readonly points = signal<readonly RulePoint[]>([]);
  protected readonly state = new ActionState();
  private readonly facts = computed(() => new Map(this.points().map((p) => [p.key, p.facts])));

  constructor() {
    void this.api.points().then(
      (points) => this.points.set(points),
      () => undefined,
    );
    effect(() => {
      const page = this.page();
      const point = this.point();
      const active = this.active();
      untracked(() => void this.load(page, point, active));
    });
  }

  protected describe(rule: Rule): string {
    return describeCondition(rule.condition, this.facts().get(rule.point) ?? []).replace(
      /^Always$/,
      'always',
    );
  }

  protected filter(point: string | null, active: string | null): void {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { ...listParams({ page: 0 }), point, active },
      queryParamsHandling: 'merge',
    });
  }

  protected show(page: number): void {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: listParams({ page }),
      queryParamsHandling: 'merge',
    });
  }

  private async load(page: number, point: string | null, active: string | null): Promise<void> {
    await this.state.run(async () =>
      this.rules.set(
        await this.api.rules(page, 20, point ?? undefined, active ? active === 'true' : undefined),
      ),
    );
  }
}
