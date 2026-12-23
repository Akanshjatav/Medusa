import { DatePipe } from '@angular/common';
import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatDialog } from '@angular/material/dialog';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatTableModule } from '@angular/material/table';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { ActionState } from '../../core/ui/action-state';
import { listParams, toPage } from '../../core/ui/list-query';
import { PageHeader } from '../../core/ui/page-header';
import { decideTask } from './decide';
import { APPROVALS_URL, MyTask, Page, RECORD_URLS, WorkflowApi } from './workflow-api';
import { WorkflowStatus } from './workflow-labels';

/** The approval tasks waiting for the logged-in user, or those they decided, newest first. */
@Component({
  imports: [
    DatePipe,
    MatButtonModule,
    MatButtonToggleModule,
    MatPaginatorModule,
    MatTableModule,
    PageHeader,
    RouterLink,
    WorkflowStatus,
  ],
  selector: 'app-my-tasks',
  template: `
    <app-page-header title="My tasks" />
    <section class="panel flush">
      <div class="toolbar">
        <mat-button-toggle-group
          aria-label="Which tasks"
          [value]="decided() ? 'decided' : 'open'"
          (change)="show(0, $event.value === 'decided')"
        >
          <mat-button-toggle value="open">Waiting for me</mat-button-toggle>
          <mat-button-toggle value="decided">Decided</mat-button-toggle>
        </mat-button-toggle-group>
      </div>
      <p class="error" role="alert">{{ state.error() }}</p>
      @if (tasks(); as tasks) {
        <table mat-table [dataSource]="tasks.items">
          <ng-container matColumnDef="record">
            <th mat-header-cell *matHeaderCellDef>Record</th>
            <td mat-cell *matCellDef="let task">
              @if (recordUrl(task); as url) {
                <a class="record-link" [routerLink]="[url, task.subjectId]">{{ task.reference }}</a>
              } @else {
                {{ task.reference }}
              }
              <div class="muted">{{ task.subjectName }}{{ facts(task) }}</div>
            </td>
          </ng-container>
          <ng-container matColumnDef="step">
            <th mat-header-cell *matHeaderCellDef>Step</th>
            <td mat-cell *matCellDef="let task">
              <a class="record-link" [routerLink]="[approvalsUrl, task.instanceId]">{{
                task.stepName
              }}</a>
              <div class="muted">
                {{ task.definitionName }}{{ task.round > 1 ? ', round ' + task.round : '' }}
              </div>
            </td>
          </ng-container>
          <ng-container matColumnDef="startedBy">
            <th mat-header-cell *matHeaderCellDef>Asked by</th>
            <td mat-cell *matCellDef="let task">{{ task.startedBy }}</td>
          </ng-container>
          <ng-container matColumnDef="when">
            <th mat-header-cell *matHeaderCellDef>{{ decided() ? 'Decided' : 'Due' }}</th>
            <td mat-cell *matCellDef="let task">
              @if (decided()) {
                {{ task.finishedAt | date: 'medium' }}
              } @else if (task.dueAt) {
                <span [class.late]="late(task)">{{ task.dueAt | date: 'medium' }}</span>
              } @else {
                <span class="muted">No due time</span>
              }
            </td>
          </ng-container>
          <ng-container matColumnDef="actions">
            <th mat-header-cell *matHeaderCellDef></th>
            <td mat-cell *matCellDef="let task" class="actions">
              @if (decided()) {
                <app-workflow-status [of]="task.status" />
              } @else {
                <button
                  matButton="filled"
                  type="button"
                  [disabled]="state.busy()"
                  (click)="decide(task, 'APPROVE')"
                >
                  Approve
                </button>
                <button
                  matButton="outlined"
                  type="button"
                  [disabled]="state.busy()"
                  (click)="decide(task, 'REJECT')"
                >
                  Reject
                </button>
              }
            </td>
          </ng-container>
          <tr mat-header-row *matHeaderRowDef="columns"></tr>
          <tr mat-row *matRowDef="let row; columns: columns"></tr>
        </table>
        @if (!tasks.totalItems) {
          <p class="empty">
            {{ decided() ? 'You have not decided any task yet.' : 'Nothing is waiting for you.' }}
          </p>
        }
        <mat-paginator
          aria-label="Pages of tasks"
          hidePageSize
          [length]="tasks.totalItems"
          [pageIndex]="tasks.page"
          [pageSize]="tasks.size"
          [disabled]="state.busy()"
          (page)="show($event.pageIndex, decided())"
        />
      } @else if (state.busy()) {
        <p class="empty">Loading…</p>
      }
    </section>
  `,
  styles: `
    .actions {
      white-space: nowrap;
      text-align: right;
    }
    .actions button + button {
      margin-left: 0.5rem;
    }
    .late {
      color: var(--mds-warning-text);
      font-weight: 600;
    }
  `,
})
export class MyTasks {
  private readonly api = inject(WorkflowApi);
  private readonly dialog = inject(MatDialog);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  /** From the address. */
  readonly page = input(0, { transform: toPage });
  readonly decided = input(false, {
    transform: (value: unknown) => value === true || value === 'true',
  });

  protected readonly approvalsUrl = APPROVALS_URL;
  protected readonly columns = ['record', 'step', 'startedBy', 'when', 'actions'];
  protected readonly tasks = signal<Page<MyTask> | undefined>(undefined);
  protected readonly state = new ActionState();

  constructor() {
    effect(() => {
      const page = this.page();
      const decided = this.decided();
      untracked(() => void this.load(page, decided));
    });
  }

  protected recordUrl(task: MyTask): string | undefined {
    return RECORD_URLS[task.subjectType];
  }

  protected facts(task: MyTask): string {
    const total = task.facts['total'];
    const currency = task.facts['currency'];
    return total === undefined ? '' : ` · ${total}${currency ? ' ' + currency : ''}`;
  }

  protected late(task: MyTask): boolean {
    return task.dueAt !== null && new Date(task.dueAt).getTime() < Date.now();
  }

  protected async decide(task: MyTask, decision: 'APPROVE' | 'REJECT'): Promise<void> {
    const done = await decideTask(this.dialog, this.api, this.state, task.id, {
      reference: task.reference,
      step: task.stepName,
      decision,
    });
    if (done) {
      await this.load(this.page(), this.decided());
    }
  }

  protected show(page: number, decided: boolean): void {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { ...listParams({ page }), decided: decided || null },
      queryParamsHandling: 'merge',
    });
  }

  private async load(page: number, decided: boolean): Promise<void> {
    await this.state.run(async () => this.tasks.set(await this.api.tasks(page, 20, decided)));
  }
}
