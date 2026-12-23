import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ApplicationRef } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { createAppConfig } from '../../app.config';
import { TokenStore } from '../../core/auth/token-store';

const API = 'https://api.example/api/v1';
const ENTRIES = [
  {
    moduleId: 'medusa-workflow',
    moduleName: 'Workflow',
    routeKey: 'workflow.tasks',
    label: 'My tasks',
  },
  {
    moduleId: 'medusa-workflow',
    moduleName: 'Workflow',
    routeKey: 'workflow.flows',
    label: 'Approval flows',
  },
];
const TASK = {
  id: 't1',
  instanceId: 'a1',
  subjectType: 'procurement.purchase-order',
  subjectName: 'Purchase orders',
  subjectId: 'po1',
  reference: 'PO-000142',
  facts: { total: 2000, currency: 'EUR' },
  definitionName: 'Purchase orders',
  round: 1,
  approvalStatus: 'RUNNING',
  stepName: 'Manager',
  approval: 'ANY',
  assigneeType: 'ROLE',
  assigneeValue: 'po-approver',
  status: 'OPEN',
  comment: null,
  startedBy: 'admin',
  createdAt: '2026-12-23T10:00:00Z',
  finishedAt: null,
  dueAt: '2026-12-23T14:00:00Z',
  escalation: false,
};
const TASKS = '/workflow/tasks?page=0&size=20&decided=false';
const SUBJECTS = [
  {
    key: 'procurement.purchase-order',
    name: 'Purchase orders',
    moduleId: 'medusa-procurement',
    facts: [
      { key: 'total', label: 'Order total', type: 'NUMBER' },
      { key: 'currency', label: 'Currency', type: 'TEXT' },
    ],
  },
];
const FLOW = {
  id: 'f1',
  key: 'orders',
  name: 'Orders',
  description: null,
  subjectType: 'procurement.purchase-order',
  subjectName: 'Purchase orders',
  subjectAvailable: true,
  versions: [
    {
      number: 1,
      status: 'DRAFT',
      steps: 0,
      createdAt: '2026-12-23T10:00:00Z',
      updatedAt: '2026-12-23T10:00:00Z',
      publishedAt: null,
      retiredAt: null,
    },
  ],
  createdAt: '2026-12-23T10:00:00Z',
  updatedAt: '2026-12-23T10:00:00Z',
};
const DRAFT = {
  definitionId: 'f1',
  number: 1,
  status: 'DRAFT',
  revision: 1,
  steps: [],
  createdAt: '2026-12-23T10:00:00Z',
  updatedAt: '2026-12-23T10:00:00Z',
  publishedAt: null,
  retiredAt: null,
};

describe('the workflow module', () => {
  let http: HttpTestingController;
  let harness: RouterTestingHarness;

  beforeEach(async () => {
    sessionStorage.clear();
    TestBed.configureTestingModule({
      providers: [
        ...createAppConfig({ apiBaseUrl: 'https://api.example', instanceName: 'Acme' }).providers,
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    harness = await RouterTestingHarness.create();
  });

  afterEach(() => http.verify());

  const text = () => document.body.textContent;
  const url = () => TestBed.inject(Router).url;
  const stable = () => TestBed.inject(ApplicationRef).whenStable();
  const request = (path: string) =>
    vi.waitFor(() => http.expectOne(`${API}${path}`), { timeout: 5000 });
  const page = (items: unknown[]) => ({ items, page: 0, size: 20, totalItems: items.length });
  const navigation = async () => (await request('/platform/navigation')).flush(ENTRIES);

  async function login(permissions: string[]) {
    TestBed.inject(TokenStore).set('token-1', new Date(Date.now() + 60_000).toISOString());
    const start = harness.navigateByUrl('/');
    (await request('/auth/me')).flush({
      id: '1',
      username: 'sam',
      email: 'sam@example.com',
      organization: { id: '2', code: 'acme', name: 'Acme Ltd' },
      roles: [],
      permissions,
    });
    await navigation();
    await start;
  }

  async function go(address: string) {
    const done = harness.navigateByUrl(address);
    await navigation();
    await done;
  }

  function button(label: string, within = document.body) {
    return vi.waitFor(() => {
      const found = Array.from(within.querySelectorAll('button')).find(
        (b) => (b.ariaLabel ?? b.textContent.trim()) === label && !b.disabled,
      );
      expect(found, `button ${label}`).toBeDefined();
      return found!;
    });
  }

  const dialog = () =>
    vi.waitFor(() => {
      const found = document.querySelector<HTMLElement>('mat-dialog-container');
      expect(found, 'dialog').not.toBeNull();
      return found!;
    });

  function type(field: HTMLInputElement | HTMLTextAreaElement, value: string) {
    field.value = value;
    field.dispatchEvent(new Event('input'));
  }

  async function choose(select: string, option: string) {
    document.querySelector<HTMLElement>(`${select} .mat-mdc-select-trigger`)!.click();
    await stable();
    const match = await vi.waitFor(() => {
      const found = Array.from(document.querySelectorAll<HTMLElement>('mat-option')).find(
        (o) => o.textContent.trim() === option,
      );
      expect(found, `option ${option}`).toBeDefined();
      return found!;
    });
    match.click();
    await stable();
  }

  async function openTasks() {
    await login(['workflow.task.decide']);
    await go('/apps/workflow/tasks');
    (await request(TASKS)).flush(page([TASK]));
    await vi.waitFor(() => expect(text()).toContain('PO-000142'));
    await stable();
  }

  it('lists the tasks waiting for me and approves one with a comment', async () => {
    await openTasks();
    expect(text()).toContain('2000 EUR');
    expect(text()).toContain('Manager');
    (await button('Approve')).click();
    const opened = await dialog();
    await stable();
    type(opened.querySelector('textarea')!, ' Within budget ');
    (await button('Approve', opened)).click();
    const decision = await request('/workflow/tasks/t1/decision');
    expect(decision.request.body).toEqual({ decision: 'APPROVE', comment: 'Within budget' });
    decision.flush({});
    (await request(TASKS)).flush(page([]));
    await vi.waitFor(() => expect(text()).toContain('Nothing is waiting for you.'));
  });

  it('needs a reason to reject, and shows a refusal from the record', async () => {
    await openTasks();
    (await button('Reject')).click();
    const opened = await dialog();
    await stable();
    (await button('Reject', opened)).click();
    await vi.waitFor(() => expect(opened.textContent).toContain('Say why'));
    type(opened.querySelector('textarea')!, 'Too much');
    (await button('Reject', opened)).click();
    const decision = await request('/workflow/tasks/t1/decision');
    expect(decision.request.body).toEqual({ decision: 'REJECT', comment: 'Too much' });
    decision.flush(
      { detail: 'Finance approves orders of 1000 or more.', code: 'FORBIDDEN' },
      { status: 403, statusText: 'Forbidden' },
    );
    await vi.waitFor(() => expect(text()).toContain('Finance approves orders of 1000 or more.'));
  });

  it('builds a draft step with a condition, saves and publishes it', async () => {
    await login(['workflow.read', 'workflow.manage']);
    await go('/apps/workflow/flows/f1');
    (await request('/workflow/definitions/f1')).flush(FLOW);
    (await request('/workflow/subjects')).flush(SUBJECTS);
    (await request('/workflow/definitions/f1/versions/1')).flush(DRAFT);
    await vi.waitFor(() => expect(text()).toContain('Version 1 · Draft'));
    await stable();
    (await button('+ Add step')).click();
    await stable();
    const fields = () => Array.from(document.querySelectorAll<HTMLInputElement>('.step input'));
    type(fields()[0], 'Manager');
    type(fields()[1], 'manager');
    type(fields()[2], 'po-approver');
    (await button('+ Comparison')).click();
    await stable();
    const value = Array.from(
      document.querySelectorAll<HTMLInputElement>('app-condition-editor input'),
    ).at(-1)!;
    type(value, '1000');
    await stable();
    (await button('Save draft')).click();
    const save = await request('/workflow/definitions/f1/draft');
    expect(save.request.method).toBe('PUT');
    expect(save.request.body).toEqual({
      steps: [
        {
          key: 'manager',
          name: 'Manager',
          approval: 'ANY',
          assignees: [{ type: 'ROLE', value: 'po-approver' }],
          condition: { fact: 'total', operator: 'GE', value: '1000' },
          deadline: null,
        },
      ],
    });
    const saved = { ...DRAFT, revision: 2, steps: save.request.body.steps };
    save.flush(saved);
    (await request('/workflow/definitions/f1')).flush(FLOW);
    await stable();
    (await button('Publish version 1')).click();
    (await button('Publish', await dialog())).click();
    const publish = await request('/workflow/definitions/f1/draft/publish');
    expect(publish.request.body).toEqual({ revision: 2 });
    publish.flush({ ...FLOW, versions: [{ ...FLOW.versions[0], status: 'PUBLISHED' }] });
    (await request('/workflow/definitions/f1/versions/1')).flush({ ...saved, status: 'PUBLISHED' });
    await vi.waitFor(() => expect(text()).toContain('A published version never changes'));
    expect(text()).toContain('when Order total is at least 1000');
  });
});
