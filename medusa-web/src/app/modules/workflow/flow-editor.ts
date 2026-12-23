import { DatePipe } from '@angular/common';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { Router } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { ActionState } from '../../core/ui/action-state';
import {
  Condition,
  ConditionEditor,
  describeCondition,
  Fact,
} from '../../core/ui/condition-editor';
import { ConfirmDialog, ConfirmDialogData } from '../../core/ui/confirm-dialog';
import { PageHeader } from '../../core/ui/page-header';
import {
  ApprovalMode,
  AssigneeType,
  Flow,
  FlowStep,
  FLOWS_URL,
  MANAGE_FLOWS,
  OverdueAction,
  Subject,
  Version,
  WorkflowApi,
} from './workflow-api';
import { assigneeLabel } from './workflow-labels';

/** A step as it is edited: every field plain and changeable. */
interface EditedStep {
  key: string;
  name: string;
  approval: ApprovalMode;
  assignees: { type: AssigneeType; value: string }[];
  condition: Condition | null;
  hasDeadline: boolean;
  hours: number;
  action: OverdueAction;
  escalateType: AssigneeType;
  escalateValue: string;
}

/**
 * A flow with its versions. The draft is edited here, step by step, and published; published and
 * retired versions are shown as they are.
 */
@Component({
  imports: [
    ConditionEditor,
    DatePipe,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    PageHeader,
  ],
  selector: 'app-flow-editor',
  styles: `
    .details {
      display: grid;
      grid-template-columns: minmax(0, 1fr) minmax(0, 1fr) auto;
      gap: 0.75rem;
      align-items: start;
    }
    .versions {
      display: flex;
      gap: 0.5rem;
      flex-wrap: wrap;
      margin-bottom: 1rem;
    }
    .step {
      border: 1px solid var(--mds-line);
      border-radius: var(--mds-radius-small);
      padding: 1rem;
      margin-bottom: 1rem;
    }
    .step h3 {
      margin: 0 0 0.75rem;
      font-size: 1rem;
      display: flex;
      gap: 0.5rem;
      align-items: center;
    }
    .step h3 .grow {
      flex: 1;
    }
    .row {
      display: flex;
      gap: 0.75rem;
      flex-wrap: wrap;
      align-items: center;
    }
    .row mat-form-field {
      width: 10.5rem;
    }
    .row mat-form-field.wide {
      width: 16rem;
    }
    h4 {
      margin: 0.75rem 0 0.25rem;
      font-size: 0.875rem;
      color: var(--mds-muted);
    }
    .read-only li {
      margin: 0.5rem 0;
    }
    .buttons {
      display: flex;
      gap: 0.5rem;
      flex-wrap: wrap;
    }
  `,
  template: `
    @if (flow(); as flow) {
      <app-page-header [title]="flow.name" [crumbs]="crumbs">
        @if (mayManage && !hasPublished(flow)) {
          <button matButton type="button" [disabled]="state.busy()" (click)="remove(flow)">
            Delete flow
          </button>
        }
      </app-page-header>
      <p class="error" role="alert">{{ state.error() }}</p>
      <section class="panel">
        <p class="muted">
          Approves {{ flow.subjectName }}. Key {{ flow.key }}.
          @if (!flow.subjectAvailable) {
            Its module is switched off, so it approves nothing now.
          }
        </p>
        @if (mayManage) {
          <div class="details">
            <mat-form-field appearance="outline">
              <mat-label>Name</mat-label>
              <input
                matInput
                maxlength="100"
                [value]="name()"
                (input)="name.set($any($event.target).value)"
              />
            </mat-form-field>
            <mat-form-field appearance="outline">
              <mat-label>Description (optional)</mat-label>
              <input
                matInput
                maxlength="500"
                [value]="description()"
                (input)="description.set($any($event.target).value)"
              />
            </mat-form-field>
            <button
              matButton="outlined"
              type="button"
              [disabled]="state.busy() || !detailsChanged()"
              (click)="rename(flow)"
            >
              Save name
            </button>
          </div>
        } @else if (flow.description) {
          <p>{{ flow.description }}</p>
        }
      </section>

      <section class="panel">
        <div class="versions" role="group" aria-label="Versions">
          @for (version of flow.versions; track version.number) {
            <button
              type="button"
              [matButton]="shown()?.number === version.number ? 'filled' : 'outlined'"
              (click)="open(flow, version.number)"
            >
              Version {{ version.number }} · {{ versionLabel(version.status) }}
            </button>
          }
          @if (mayManage && !hasDraft(flow)) {
            <button matButton type="button" [disabled]="state.busy()" (click)="startDraft(flow)">
              + New draft from the published version
            </button>
          }
        </div>

        @if (shown(); as version) {
          @if (editing()) {
            <p class="muted">
              Draft, saved {{ version.updatedAt | date: 'medium' }}. Steps run in order; a step
              whose condition does not hold is skipped.
            </p>
            @for (step of steps(); track step; let i = $index) {
              <div class="step">
                <h3>
                  <span class="grow">Step {{ i + 1 }}</span>
                  <button
                    matButton
                    type="button"
                    [disabled]="i === 0"
                    (click)="move(i, -1)"
                    aria-label="Move up"
                  >
                    ↑
                  </button>
                  <button
                    matButton
                    type="button"
                    [disabled]="i === steps().length - 1"
                    (click)="move(i, 1)"
                    aria-label="Move down"
                  >
                    ↓
                  </button>
                  <button matButton type="button" (click)="removeStep(i)">Remove step</button>
                </h3>
                <div class="row">
                  <mat-form-field appearance="outline">
                    <mat-label>Name</mat-label>
                    <input
                      matInput
                      maxlength="100"
                      [value]="step.name"
                      (input)="step.name = $any($event.target).value; touched()"
                    />
                  </mat-form-field>
                  <mat-form-field appearance="outline">
                    <mat-label>Key</mat-label>
                    <input
                      matInput
                      maxlength="40"
                      [value]="step.key"
                      (input)="step.key = $any($event.target).value; touched()"
                    />
                  </mat-form-field>
                  <mat-form-field appearance="outline">
                    <mat-label>Decided by</mat-label>
                    <mat-select
                      [value]="step.approval"
                      (selectionChange)="step.approval = $event.value; touched()"
                    >
                      <mat-option value="ANY">Any one of them</mat-option>
                      <mat-option value="ALL">All of them</mat-option>
                    </mat-select>
                  </mat-form-field>
                </div>
                <h4>Who is asked</h4>
                @for (assignee of step.assignees; track assignee; let a = $index) {
                  <div class="row">
                    <mat-form-field appearance="outline">
                      <mat-label>Kind</mat-label>
                      <mat-select
                        [value]="assignee.type"
                        (selectionChange)="assignee.type = $event.value; touched()"
                      >
                        <mat-option value="ROLE">Role</mat-option>
                        <mat-option value="USER">Person</mat-option>
                      </mat-select>
                    </mat-form-field>
                    <mat-form-field appearance="outline" class="wide">
                      <mat-label>{{
                        assignee.type === 'ROLE' ? 'Role code' : 'Username'
                      }}</mat-label>
                      <input
                        matInput
                        maxlength="100"
                        [value]="assignee.value"
                        (input)="assignee.value = $any($event.target).value; touched()"
                      />
                    </mat-form-field>
                    @if (step.assignees.length > 1) {
                      <button
                        matButton
                        type="button"
                        (click)="step.assignees.splice(a, 1); touched()"
                      >
                        Remove
                      </button>
                    }
                  </div>
                }
                @if (step.assignees.length < 10) {
                  <button
                    matButton
                    type="button"
                    (click)="step.assignees.push({ type: 'ROLE', value: '' }); touched()"
                  >
                    + Someone else
                  </button>
                }
                <h4>When it applies</h4>
                <app-condition-editor
                  [facts]="facts()"
                  [condition]="step.condition"
                  (conditionChange)="step.condition = $event; touched()"
                />
                <h4>Due time</h4>
                <div class="row">
                  <mat-form-field appearance="outline">
                    <mat-label>Due</mat-label>
                    <mat-select
                      [value]="step.hasDeadline"
                      (selectionChange)="step.hasDeadline = $event.value; touched()"
                    >
                      <mat-option [value]="false">No due time</mat-option>
                      <mat-option [value]="true">Within some hours</mat-option>
                    </mat-select>
                  </mat-form-field>
                  @if (step.hasDeadline) {
                    <mat-form-field appearance="outline">
                      <mat-label>Hours</mat-label>
                      <input
                        matInput
                        type="number"
                        min="1"
                        max="720"
                        [value]="step.hours"
                        (input)="step.hours = +$any($event.target).value; touched()"
                      />
                    </mat-form-field>
                    <mat-form-field appearance="outline">
                      <mat-label>Then</mat-label>
                      <mat-select
                        [value]="step.action"
                        (selectionChange)="step.action = $event.value; touched()"
                      >
                        <mat-option value="ESCALATE">Escalate</mat-option>
                        <mat-option value="REJECT">Reject</mat-option>
                      </mat-select>
                    </mat-form-field>
                    @if (step.action === 'ESCALATE') {
                      <mat-form-field appearance="outline">
                        <mat-label>To</mat-label>
                        <mat-select
                          [value]="step.escalateType"
                          (selectionChange)="step.escalateType = $event.value; touched()"
                        >
                          <mat-option value="ROLE">Role</mat-option>
                          <mat-option value="USER">Person</mat-option>
                        </mat-select>
                      </mat-form-field>
                      <mat-form-field appearance="outline">
                        <mat-label>{{
                          step.escalateType === 'ROLE' ? 'Role code' : 'Username'
                        }}</mat-label>
                        <input
                          matInput
                          maxlength="100"
                          [value]="step.escalateValue"
                          (input)="step.escalateValue = $any($event.target).value; touched()"
                        />
                      </mat-form-field>
                    }
                  }
                </div>
              </div>
            }
            <div class="buttons">
              @if (steps().length < 20) {
                <button matButton type="button" (click)="addStep()">+ Add step</button>
              }
              <button
                matButton="outlined"
                type="button"
                [disabled]="state.busy() || !dirty()"
                (click)="save(flow)"
              >
                Save draft
              </button>
              <button
                matButton="filled"
                type="button"
                [disabled]="state.busy() || !steps().length"
                (click)="publish(flow)"
              >
                Publish version {{ version.number }}
              </button>
              @if (hasPublished(flow)) {
                <button matButton type="button" [disabled]="state.busy()" (click)="discard(flow)">
                  Discard draft
                </button>
              }
            </div>
          } @else {
            <p class="muted">
              {{ versionLabel(version.status) }}
              @if (version.publishedAt) {
                · published {{ version.publishedAt | date: 'medium' }}
              }
              @if (version.retiredAt) {
                · retired {{ version.retiredAt | date: 'medium' }}
              }
            </p>
            <p class="muted">
              A published version never changes: make a new draft to change the flow.
            </p>
            <ol class="read-only">
              @for (step of version.steps; track step.key) {
                <li>
                  <strong>{{ step.name }}</strong>:
                  {{ step.approval === 'ALL' ? 'all of' : 'any one of' }}
                  {{ assignees(step) }}
                  @if (step.condition) {
                    · when {{ describe(step.condition) }}
                  }
                  @if (step.deadline; as deadline) {
                    · within {{ deadline.hours }} h, then
                    {{
                      deadline.action === 'REJECT' ? 'rejected' : 'escalated to ' + escalation(step)
                    }}
                  }
                </li>
              } @empty {
                <li class="muted">No steps.</li>
              }
            </ol>
          }
        }
      </section>
    } @else {
      <app-page-header title="Approval flow" [crumbs]="crumbs" />
      <p class="error" role="alert">{{ state.error() }}</p>
      @if (state.busy()) {
        <p class="muted">Loading…</p>
      }
    }
  `,
})
export class FlowEditor {
  private readonly api = inject(WorkflowApi);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);

  /** From the address. */
  readonly id = input.required<string>();

  protected readonly crumbs = [{ label: 'Approval flows', url: FLOWS_URL }];
  protected readonly mayManage = inject(AuthService).hasPermission(MANAGE_FLOWS);
  protected readonly flow = signal<Flow | undefined>(undefined);
  protected readonly shown = signal<Version | undefined>(undefined);
  protected readonly steps = signal<EditedStep[]>([]);
  protected readonly dirty = signal(false);
  protected readonly name = signal('');
  protected readonly description = signal('');
  protected readonly state = new ActionState();
  private readonly subjects = signal<readonly Subject[]>([]);

  protected readonly facts = computed<readonly Fact[]>(
    () => this.subjects().find((subject) => subject.key === this.flow()?.subjectType)?.facts ?? [],
  );
  protected readonly editing = computed(() => this.mayManage && this.shown()?.status === 'DRAFT');
  protected readonly detailsChanged = computed(() => {
    const flow = this.flow();
    return (
      !!flow &&
      !!this.name().trim() &&
      (this.name().trim() !== flow.name || (this.description().trim() || null) !== flow.description)
    );
  });

  constructor() {
    effect(() => {
      const id = this.id();
      untracked(() => void this.load(id));
    });
  }

  protected versionLabel(status: Version['status']): string {
    return status === 'DRAFT' ? 'Draft' : status === 'PUBLISHED' ? 'Published' : 'Retired';
  }

  protected hasDraft(flow: Flow): boolean {
    return flow.versions.some((version) => version.status === 'DRAFT');
  }

  protected hasPublished(flow: Flow): boolean {
    return flow.versions.some((version) => version.status !== 'DRAFT');
  }

  protected describe(condition: Condition): string {
    return describeCondition(condition, this.facts());
  }

  protected assignees(step: FlowStep): string {
    return step.assignees.map(assigneeLabel).join(', ');
  }

  protected escalation(step: FlowStep): string {
    return step.deadline?.escalateTo ? assigneeLabel(step.deadline.escalateTo) : '';
  }

  protected touched(): void {
    this.dirty.set(true);
  }

  protected addStep(): void {
    const number = this.steps().length + 1;
    this.steps.update((steps) => [
      ...steps,
      {
        key: `step-${number}`,
        name: `Step ${number}`,
        approval: 'ANY',
        assignees: [{ type: 'ROLE', value: '' }],
        condition: null,
        hasDeadline: false,
        hours: 24,
        action: 'ESCALATE',
        escalateType: 'USER',
        escalateValue: '',
      },
    ]);
    this.touched();
  }

  protected removeStep(index: number): void {
    this.steps.update((steps) => steps.filter((_, i) => i !== index));
    this.touched();
  }

  protected move(index: number, by: number): void {
    this.steps.update((steps) => {
      const moved = [...steps];
      [moved[index], moved[index + by]] = [moved[index + by], moved[index]];
      return moved;
    });
    this.touched();
  }

  protected async open(flow: Flow, number: number): Promise<void> {
    if (this.dirty() && !(await this.confirmLeave())) {
      return;
    }
    await this.state.run(async () => this.show(await this.api.version(flow.id, number)));
  }

  /** A new draft starts as a copy of the published version. */
  protected async startDraft(flow: Flow): Promise<void> {
    const published = flow.versions.find((version) => version.status === 'PUBLISHED');
    await this.state.run(async () => {
      const steps = published ? (await this.api.version(flow.id, published.number)).steps : [];
      const draft = await this.api.saveDraft(flow.id, steps);
      this.flow.set(await this.api.flow(flow.id));
      this.show(draft);
    });
  }

  protected async save(flow: Flow): Promise<void> {
    await this.state.run(async () => {
      const draft = await this.api.saveDraft(flow.id, this.toSteps());
      this.flow.set(await this.api.flow(flow.id));
      this.show(draft);
    });
  }

  protected async publish(flow: Flow): Promise<void> {
    const version = this.shown();
    if (!version) {
      return;
    }
    const data: ConfirmDialogData = {
      title: `Publish version ${version.number} of ${flow.name}?`,
      message:
        'New approvals start on it. Approvals already running carry on with the version they started on.',
      action: 'Publish',
    };
    if (!(await this.confirm(data))) {
      return;
    }
    await this.state.run(async () => {
      const revision = this.dirty()
        ? (await this.api.saveDraft(flow.id, this.toSteps())).revision
        : version.revision;
      const updated = await this.api.publish(flow.id, revision);
      this.flow.set(updated);
      this.show(await this.api.version(flow.id, version.number));
    });
  }

  protected async discard(flow: Flow): Promise<void> {
    const data: ConfirmDialogData = {
      title: 'Discard the draft?',
      message: 'Its changes are lost. The published version stays as it is.',
      action: 'Discard',
    };
    if (!(await this.confirm(data))) {
      return;
    }
    await this.state.run(async () => {
      const updated = await this.api.discardDraft(flow.id);
      this.flow.set(updated);
      await this.showLatest(updated);
    });
  }

  protected async rename(flow: Flow): Promise<void> {
    await this.state.run(async () => {
      const updated = await this.api.renameFlow(
        flow.id,
        this.name().trim(),
        this.description().trim() || null,
      );
      this.flow.set(updated);
    });
  }

  protected async remove(flow: Flow): Promise<void> {
    const data: ConfirmDialogData = {
      title: `Delete ${flow.name}?`,
      message: 'It was never published, so nothing depends on it.',
      action: 'Delete',
    };
    if (!(await this.confirm(data))) {
      return;
    }
    const done = await this.state.run(async () => this.api.deleteFlow(flow.id));
    if (done) {
      await this.router.navigate([FLOWS_URL]);
    }
  }

  private async load(id: string): Promise<void> {
    await this.state.run(async () => {
      const [flow, subjects] = await Promise.all([this.api.flow(id), this.api.subjects()]);
      this.subjects.set(subjects);
      this.flow.set(flow);
      this.name.set(flow.name);
      this.description.set(flow.description ?? '');
      await this.showLatest(flow);
    });
  }

  /** The draft when there is one, else the published version. */
  private async showLatest(flow: Flow): Promise<void> {
    const version =
      flow.versions.find((one) => one.status === 'DRAFT') ??
      flow.versions.find((one) => one.status === 'PUBLISHED') ??
      flow.versions[0];
    if (version) {
      this.show(await this.api.version(flow.id, version.number));
    }
  }

  private show(version: Version): void {
    this.shown.set(version);
    this.steps.set(version.steps.map(toEdited));
    this.dirty.set(false);
  }

  private toSteps(): FlowStep[] {
    return this.steps().map((step) => ({
      key: step.key.trim(),
      name: step.name.trim(),
      approval: step.approval,
      assignees: step.assignees.map(({ type, value }) => ({ type, value: value.trim() })),
      condition: step.condition,
      deadline: step.hasDeadline
        ? {
            hours: step.hours,
            action: step.action,
            escalateTo:
              step.action === 'ESCALATE'
                ? { type: step.escalateType, value: step.escalateValue.trim() }
                : null,
          }
        : null,
    }));
  }

  private confirmLeave(): Promise<boolean> {
    return this.confirm({
      title: 'Leave the draft without saving?',
      message: 'Its unsaved changes are lost.',
      action: 'Leave',
    });
  }

  private async confirm(data: ConfirmDialogData): Promise<boolean> {
    const dialog = this.dialog.open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, {
      data,
    });
    return (await firstValueFrom(dialog.afterClosed())) === true;
  }
}

function toEdited(step: FlowStep): EditedStep {
  return {
    key: step.key,
    name: step.name,
    approval: step.approval,
    assignees: step.assignees.map(({ type, value }) => ({ type, value })),
    condition: step.condition ?? null,
    hasDeadline: !!step.deadline,
    hours: step.deadline?.hours ?? 24,
    action: step.deadline?.action ?? 'ESCALATE',
    escalateType: step.deadline?.escalateTo?.type ?? 'USER',
    escalateValue: step.deadline?.escalateTo?.value ?? '',
  };
}
