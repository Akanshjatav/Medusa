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
import { listParams, toPage } from '../../core/ui/list-query';
import { PageHeader } from '../../core/ui/page-header';
import { NewFlowDialog } from './new-flow-dialog';
import { Flow, FlowListItem, FLOWS_URL, MANAGE_FLOWS, Page, WorkflowApi } from './workflow-api';

/** The organization's approval flows: one for each kind of record that needs approval. */
@Component({
  imports: [DatePipe, MatButtonModule, MatPaginatorModule, MatTableModule, PageHeader, RouterLink],
  selector: 'app-approval-flows',
  template: `
    <app-page-header title="Approval flows">
      @if (mayManage) {
        <button matButton="filled" type="button" (click)="add()">New flow</button>
      }
    </app-page-header>
    <section class="panel flush">
      <p class="muted intro">
        A published flow decides who approves which records. Records without a flow are approved as
        before.
      </p>
      <p class="error" role="alert">{{ state.error() }}</p>
      @if (flows(); as flows) {
        <table mat-table [dataSource]="flows.items">
          <ng-container matColumnDef="name">
            <th mat-header-cell *matHeaderCellDef>Flow</th>
            <td mat-cell *matCellDef="let flow">
              <a class="record-link" [routerLink]="[flowsUrl, flow.id]">{{ flow.name }}</a>
              <div class="muted">{{ flow.key }}</div>
            </td>
          </ng-container>
          <ng-container matColumnDef="subject">
            <th mat-header-cell *matHeaderCellDef>Approves</th>
            <td mat-cell *matCellDef="let flow">{{ flow.subjectName }}</td>
          </ng-container>
          <ng-container matColumnDef="published">
            <th mat-header-cell *matHeaderCellDef>Published</th>
            <td mat-cell *matCellDef="let flow">
              @if (flow.publishedVersion) {
                <span class="chip good">Version {{ flow.publishedVersion }}</span>
              } @else {
                <span class="muted">Not yet</span>
              }
            </td>
          </ng-container>
          <ng-container matColumnDef="draft">
            <th mat-header-cell *matHeaderCellDef>Draft</th>
            <td mat-cell *matCellDef="let flow">
              {{ flow.draftVersion ? 'Version ' + flow.draftVersion : '' }}
            </td>
          </ng-container>
          <ng-container matColumnDef="updatedAt">
            <th mat-header-cell *matHeaderCellDef>Changed</th>
            <td mat-cell *matCellDef="let flow">{{ flow.updatedAt | date: 'mediumDate' }}</td>
          </ng-container>
          <tr mat-header-row *matHeaderRowDef="columns"></tr>
          <tr mat-row *matRowDef="let row; columns: columns"></tr>
        </table>
        @if (!flows.totalItems) {
          <p class="empty">No approval flow yet.</p>
        }
        <mat-paginator
          aria-label="Pages of approval flows"
          hidePageSize
          [length]="flows.totalItems"
          [pageIndex]="flows.page"
          [pageSize]="flows.size"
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
export class ApprovalFlows {
  private readonly api = inject(WorkflowApi);
  private readonly dialog = inject(MatDialog);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  /** From the address. */
  readonly page = input(0, { transform: toPage });

  protected readonly flowsUrl = FLOWS_URL;
  protected readonly mayManage = inject(AuthService).hasPermission(MANAGE_FLOWS);
  protected readonly columns = ['name', 'subject', 'published', 'draft', 'updatedAt'];
  protected readonly flows = signal<Page<FlowListItem> | undefined>(undefined);
  protected readonly state = new ActionState();

  constructor() {
    effect(() => {
      const page = this.page();
      untracked(() => void this.load(page));
    });
  }

  protected async add(): Promise<void> {
    const made = await firstValueFrom(
      this.dialog.open<NewFlowDialog, void, Flow>(NewFlowDialog).afterClosed(),
    );
    if (made) {
      await this.router.navigate([FLOWS_URL, made.id]);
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
    await this.state.run(async () => this.flows.set(await this.api.flows(page, 20)));
  }
}
