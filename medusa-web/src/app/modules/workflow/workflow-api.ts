import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { APP_CONFIG } from '../../core/config/app-config';
import { Condition, Fact } from '../../core/ui/condition-editor';

// The permissions of WorkflowModule in the backend.
export const READ_FLOWS = 'workflow.read';
export const MANAGE_FLOWS = 'workflow.manage';

/** Where the pages live, as registered in the manifest. */
export const TASKS_URL = '/apps/workflow/tasks';
export const APPROVALS_URL = '/apps/workflow/tasks/approvals';
export const FLOWS_URL = '/apps/workflow/flows';

/** Where a record of another module is shown, by its kind. */
export const RECORD_URLS: Record<string, string> = {
  'procurement.purchase-order': '/apps/procurement/orders',
};

export interface Page<T> {
  readonly items: readonly T[];
  readonly page: number;
  readonly size: number;
  readonly totalItems: number;
}

export type ApprovalMode = 'ANY' | 'ALL';
export type AssigneeType = 'ROLE' | 'USER';
export type OverdueAction = 'ESCALATE' | 'REJECT';
export type ApprovalStatus = 'RUNNING' | 'APPROVED' | 'REJECTED' | 'CANCELLED';
export type TaskStatus = 'OPEN' | 'APPROVED' | 'REJECTED' | 'CLOSED' | 'ESCALATED';
export type StepState = 'SKIPPED' | 'WAITING' | 'APPROVED' | 'REJECTED' | 'NOT_REACHED';
export type VersionStatus = 'DRAFT' | 'PUBLISHED' | 'RETIRED';
export type HistoryEvent =
  | 'STARTED'
  | 'STEP_SKIPPED'
  | 'STEP_STARTED'
  | 'TASK_APPROVED'
  | 'TASK_REJECTED'
  | 'STEP_APPROVED'
  | 'STEP_ESCALATED'
  | 'STEP_TIMED_OUT'
  | 'APPROVED'
  | 'REJECTED'
  | 'CANCELLED';

export interface Assignee {
  readonly type: AssigneeType;
  readonly value: string;
}

export interface Deadline {
  readonly hours: number;
  readonly action: OverdueAction;
  readonly escalateTo?: Assignee | null;
}

export interface FlowStep {
  readonly key: string;
  readonly name: string;
  readonly approval: ApprovalMode;
  readonly assignees: readonly Assignee[];
  readonly condition?: Condition | null;
  readonly deadline?: Deadline | null;
}

export interface Subject {
  readonly key: string;
  readonly name: string;
  readonly moduleId: string;
  readonly facts: readonly Fact[];
}

export interface FlowListItem {
  readonly id: string;
  readonly key: string;
  readonly name: string;
  readonly subjectType: string;
  readonly subjectName: string;
  readonly publishedVersion: number | null;
  readonly draftVersion: number | null;
  readonly updatedAt: string;
}

export interface VersionSummary {
  readonly number: number;
  readonly status: VersionStatus;
  readonly steps: number;
  readonly createdAt: string;
  readonly updatedAt: string;
  readonly publishedAt: string | null;
  readonly retiredAt: string | null;
}

export interface Flow {
  readonly id: string;
  readonly key: string;
  readonly name: string;
  readonly description: string | null;
  readonly subjectType: string;
  readonly subjectName: string;
  readonly subjectAvailable: boolean;
  readonly versions: readonly VersionSummary[];
  readonly createdAt: string;
  readonly updatedAt: string;
}

export interface Version {
  readonly definitionId: string;
  readonly number: number;
  readonly status: VersionStatus;
  readonly revision: number;
  readonly steps: readonly FlowStep[];
  readonly createdAt: string;
  readonly updatedAt: string;
  readonly publishedAt: string | null;
  readonly retiredAt: string | null;
}

export interface MyTask {
  readonly id: string;
  readonly instanceId: string;
  readonly subjectType: string;
  readonly subjectName: string;
  readonly subjectId: string;
  readonly reference: string;
  readonly facts: Readonly<Record<string, unknown>>;
  readonly definitionName: string;
  readonly round: number;
  readonly approvalStatus: ApprovalStatus;
  readonly stepName: string;
  readonly approval: ApprovalMode;
  readonly assigneeType: AssigneeType;
  readonly assigneeValue: string;
  readonly status: TaskStatus;
  readonly comment: string | null;
  readonly startedBy: string;
  readonly createdAt: string;
  readonly finishedAt: string | null;
  readonly dueAt: string | null;
  readonly escalation: boolean;
}

export interface TaskItem {
  readonly id: string;
  readonly assigneeType: AssigneeType;
  readonly assigneeValue: string;
  readonly status: TaskStatus;
  readonly decidedBy: string | null;
  readonly comment: string | null;
  readonly createdAt: string;
  readonly finishedAt: string | null;
  readonly dueAt: string | null;
  readonly escalation: boolean;
  readonly canDecide: boolean;
}

export interface StepItem {
  readonly index: number;
  readonly key: string;
  readonly name: string;
  readonly approval: ApprovalMode;
  readonly condition: Condition | null;
  readonly state: StepState;
  readonly tasks: readonly TaskItem[];
}

export interface HistoryItem {
  readonly sequence: number;
  readonly event: HistoryEvent;
  readonly stepKey: string | null;
  readonly actor: string | null;
  readonly comment: string | null;
  readonly at: string;
}

export interface Approval {
  readonly id: string;
  readonly subjectType: string;
  readonly subjectName: string;
  readonly subjectId: string;
  readonly reference: string;
  readonly facts: Readonly<Record<string, unknown>>;
  readonly definitionId: string;
  readonly definitionKey: string;
  readonly definitionName: string;
  readonly version: number;
  readonly round: number;
  readonly status: ApprovalStatus;
  readonly startedBy: string;
  readonly startedAt: string;
  readonly finishedAt: string | null;
  readonly steps: readonly StepItem[];
  readonly history: readonly HistoryItem[];
}

export interface NewFlow {
  readonly key: string;
  readonly name: string;
  readonly description: string | null;
  readonly subjectType: string;
}

/** Approval flows, approvals and the tasks of the logged-in user. */
@Injectable({ providedIn: 'root' })
export class WorkflowApi {
  private readonly http = inject(HttpClient);
  private readonly url = `${inject(APP_CONFIG).apiBaseUrl}/api/v1/workflow`;

  tasks(page: number, size: number, decided: boolean): Promise<Page<MyTask>> {
    return firstValueFrom(
      this.http.get<Page<MyTask>>(`${this.url}/tasks`, { params: { page, size, decided } }),
    );
  }

  decide(
    taskId: string,
    decision: 'APPROVE' | 'REJECT',
    comment: string | null,
  ): Promise<Approval> {
    return firstValueFrom(
      this.http.post<Approval>(`${this.url}/tasks/${encodeURIComponent(taskId)}/decision`, {
        decision,
        comment,
      }),
    );
  }

  approval(id: string): Promise<Approval> {
    return firstValueFrom(
      this.http.get<Approval>(`${this.url}/instances/${encodeURIComponent(id)}`),
    );
  }

  /** The record's latest approval the user may read, or null. */
  async latest(subjectType: string, subjectId: string): Promise<Approval | null> {
    const response = await firstValueFrom(
      this.http.get<Approval>(`${this.url}/approvals`, {
        params: { subjectType, subjectId },
        observe: 'response',
      }),
    );
    return response.status === 204 ? null : response.body;
  }

  subjects(): Promise<readonly Subject[]> {
    return firstValueFrom(this.http.get<readonly Subject[]>(`${this.url}/subjects`));
  }

  flows(page: number, size: number): Promise<Page<FlowListItem>> {
    return firstValueFrom(
      this.http.get<Page<FlowListItem>>(`${this.url}/definitions`, { params: { page, size } }),
    );
  }

  flow(id: string): Promise<Flow> {
    return firstValueFrom(this.http.get<Flow>(this.at(id)));
  }

  version(id: string, number: number): Promise<Version> {
    return firstValueFrom(this.http.get<Version>(`${this.at(id)}/versions/${number}`));
  }

  createFlow(flow: NewFlow): Promise<Flow> {
    return firstValueFrom(this.http.post<Flow>(`${this.url}/definitions`, { ...flow, steps: [] }));
  }

  renameFlow(id: string, name: string, description: string | null): Promise<Flow> {
    return firstValueFrom(this.http.put<Flow>(this.at(id), { name, description }));
  }

  deleteFlow(id: string): Promise<void> {
    return firstValueFrom(this.http.delete<void>(this.at(id)));
  }

  saveDraft(id: string, steps: readonly FlowStep[]): Promise<Version> {
    return firstValueFrom(this.http.put<Version>(`${this.at(id)}/draft`, { steps }));
  }

  discardDraft(id: string): Promise<Flow> {
    return firstValueFrom(this.http.delete<Flow>(`${this.at(id)}/draft`));
  }

  publish(id: string, revision: number): Promise<Flow> {
    return firstValueFrom(this.http.post<Flow>(`${this.at(id)}/draft/publish`, { revision }));
  }

  private at(id: string): string {
    return `${this.url}/definitions/${encodeURIComponent(id)}`;
  }
}
