import { DatePipe } from '@angular/common';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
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
  ACTION_LABELS,
  MANAGE_RULES,
  Rule,
  RuleAction,
  RuleHistoryItem,
  RulePoint,
  RULES_URL,
  RulesApi,
} from './rules-api';

const EVENT_LABELS: Record<RuleHistoryItem['event'], string> = {
  CREATED: 'Created',
  CHANGED: 'Changed',
  ACTIVATED: 'Switched on',
  DEACTIVATED: 'Switched off',
  DELETED: 'Deleted',
};

/**
 * A business rule: made switched off, changed only while off. Shows a panel to try the rule with
 * some facts, and the rule's history.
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
    ReactiveFormsModule,
  ],
  selector: 'app-rule-editor',
  styles: `
    form {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(16rem, 1fr));
      gap: 1rem;
    }
    .wide {
      grid-column: 1 / -1;
    }
    h2 {
      font-size: 1rem;
      margin: 0 0 0.75rem;
    }
    .try {
      display: flex;
      gap: 0.75rem;
      flex-wrap: wrap;
      align-items: center;
    }
    .try mat-form-field {
      width: 12rem;
    }
    .matches {
      font-weight: 600;
    }
    .history {
      margin: 0;
      padding-left: 1.25rem;
    }
    .history li {
      margin: 0.25rem 0;
    }
  `,
  template: `
    <app-page-header [title]="rule()?.name ?? 'New business rule'" [crumbs]="crumbs">
      @if (rule(); as rule) {
        <span status class="chip" [class.good]="rule.active">{{ rule.active ? 'On' : 'Off' }}</span>
      }
      @if (rule(); as rule) {
        @if (mayManage) {
          <button
            [matButton]="rule.active ? 'outlined' : 'filled'"
            type="button"
            [disabled]="state.busy()"
            (click)="switchTo(rule, !rule.active)"
          >
            {{ rule.active ? 'Switch off' : 'Switch on' }}
          </button>
          @if (!rule.active) {
            <button matButton type="button" [disabled]="state.busy()" (click)="remove(rule)">
              Delete
            </button>
          }
        }
      }
    </app-page-header>
    <p class="error" role="alert">{{ state.error() }}</p>

    @if (rule()?.active) {
      <section class="panel">
        <p class="muted">The rule is on, so it cannot change. Switch it off to change it.</p>
      </section>
    }

    <section class="panel">
      <form [formGroup]="form" id="rule" (ngSubmit)="save()">
        <mat-form-field appearance="outline" subscriptSizing="dynamic">
          <mat-label>Point</mat-label>
          <mat-select formControlName="point">
            @for (one of points(); track one.key) {
              <mat-option [value]="one.key">{{ one.name }}</mat-option>
            }
          </mat-select>
          <mat-hint>Where the rule is checked. Never changes.</mat-hint>
          <mat-error>Choose where the rule is checked.</mat-error>
        </mat-form-field>
        <mat-form-field appearance="outline" subscriptSizing="dynamic">
          <mat-label>Name</mat-label>
          <input matInput formControlName="name" maxlength="100" />
          <mat-error>Give the rule a name.</mat-error>
        </mat-form-field>
        <mat-form-field appearance="outline" subscriptSizing="dynamic">
          <mat-label>Key</mat-label>
          <input matInput formControlName="key" maxlength="60" />
          <mat-hint>Never changes. Used to move the rule to another installation.</mat-hint>
          <mat-error>Lowercase letters, digits and dashes.</mat-error>
        </mat-form-field>
        <mat-form-field appearance="outline" subscriptSizing="dynamic">
          <mat-label>Priority</mat-label>
          <input matInput type="number" min="1" max="1000" formControlName="priority" />
          <mat-hint
            >1 is checked first. Active rules at a point need different priorities.</mat-hint
          >
          <mat-error>A whole number from 1 to 1000.</mat-error>
        </mat-form-field>
        <mat-form-field appearance="outline" subscriptSizing="dynamic">
          <mat-label>Does</mat-label>
          <mat-select formControlName="action">
            @for (action of actions(); track action) {
              <mat-option [value]="action">{{ actionLabels[action] }}</mat-option>
            }
          </mat-select>
          <mat-error>Choose what the rule does.</mat-error>
        </mat-form-field>
        @if (form.controls.action.value === 'REQUIRE_ROLE') {
          <mat-form-field appearance="outline" subscriptSizing="dynamic">
            <mat-label>Role code</mat-label>
            <input matInput formControlName="role" maxlength="100" />
            <mat-hint>The person also needs this role.</mat-hint>
            <mat-error>Name the role.</mat-error>
          </mat-form-field>
        }
        <mat-form-field appearance="outline" subscriptSizing="dynamic" class="wide">
          <mat-label>Message</mat-label>
          <input matInput formControlName="message" maxlength="300" />
          <mat-hint>Shown to the person the rule stops.</mat-hint>
          <mat-error>Write the message, in at most 300 characters.</mat-error>
        </mat-form-field>
        <mat-form-field appearance="outline" subscriptSizing="dynamic" class="wide">
          <mat-label>Description (optional)</mat-label>
          <textarea matInput rows="2" formControlName="description" maxlength="500"></textarea>
        </mat-form-field>
      </form>
      <h2>When it applies</h2>
      <app-condition-editor
        [facts]="facts()"
        [condition]="condition()"
        [disabled]="locked()"
        (conditionChange)="condition.set($event)"
      />
      @if (!locked()) {
        <p>
          <button matButton="filled" type="submit" form="rule" [disabled]="state.busy()">
            {{ rule() ? 'Save' : 'Create, switched off' }}
          </button>
        </p>
      }
    </section>

    @if (rule(); as rule) {
      <section class="panel">
        <h2>Try it</h2>
        <p class="muted">
          Enter some values to see whether the saved rule would apply. Nothing changes.
        </p>
        <div class="try">
          @for (fact of facts(); track fact.key) {
            <mat-form-field appearance="outline" subscriptSizing="dynamic">
              <mat-label>{{ fact.label }}</mat-label>
              @if (fact.type === 'BOOLEAN') {
                <mat-select
                  [value]="trial()[fact.key] ?? ''"
                  (selectionChange)="setTrial(fact, $event.value)"
                >
                  <mat-option value="">Not given</mat-option>
                  <mat-option value="true">Yes</mat-option>
                  <mat-option value="false">No</mat-option>
                </mat-select>
              } @else {
                <input
                  matInput
                  [type]="
                    fact.type === 'NUMBER' ? 'number' : fact.type === 'DATE' ? 'date' : 'text'
                  "
                  [value]="trial()[fact.key] ?? ''"
                  (input)="setTrial(fact, $any($event.target).value)"
                />
              }
            </mat-form-field>
          }
          <button
            matButton="outlined"
            type="button"
            [disabled]="state.busy()"
            (click)="tryIt(rule)"
          >
            Try
          </button>
          <span class="matches" aria-live="polite" aria-atomic="true">{{ verdict() }}</span>
        </div>
      </section>
      <section class="panel">
        <h2>History</h2>
        <ul class="history">
          @for (item of history(); track $index) {
            <li>
              {{ eventLabels[item.event] }} by {{ item.actor }}
              <span class="muted">· {{ item.at | date: 'medium' }} · {{ summary(item) }}</span>
            </li>
          }
        </ul>
      </section>
    }
  `,
})
export class RuleEditor {
  private readonly api = inject(RulesApi);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);

  /** From the address; undefined for a new rule. */
  readonly id = input<string | undefined>(undefined);

  protected readonly crumbs = [{ label: 'Business rules', url: RULES_URL }];
  protected readonly actionLabels = ACTION_LABELS;
  protected readonly eventLabels = EVENT_LABELS;
  protected readonly mayManage = inject(AuthService).hasPermission(MANAGE_RULES);
  protected readonly rule = signal<Rule | undefined>(undefined);
  protected readonly points = signal<readonly RulePoint[]>([]);
  protected readonly history = signal<readonly RuleHistoryItem[]>([]);
  protected readonly condition = signal<Condition | null>(null);
  protected readonly trial = signal<Record<string, string>>({});
  protected readonly verdict = signal('');
  protected readonly state = new ActionState();
  protected readonly form = new FormGroup({
    point: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    name: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.pattern(/\S/)],
    }),
    key: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.pattern(/^[a-z0-9][a-z0-9-]{0,59}$/)],
    }),
    priority: new FormControl(10, {
      nonNullable: true,
      validators: [
        Validators.required,
        Validators.min(1),
        Validators.max(1000),
        Validators.pattern(/^\d+$/),
      ],
    }),
    action: new FormControl<RuleAction>('REFUSE', {
      nonNullable: true,
      validators: [Validators.required],
    }),
    role: new FormControl('', { nonNullable: true }),
    message: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.pattern(/\S/), Validators.maxLength(300)],
    }),
    description: new FormControl('', { nonNullable: true }),
  });
  private readonly pointKey = signal('');

  protected readonly point = computed(() =>
    this.points().find((one) => one.key === this.pointKey()),
  );
  protected readonly facts = computed<readonly Fact[]>(() => this.point()?.facts ?? []);
  protected readonly actions = computed<readonly RuleAction[]>(
    () => this.point()?.actions ?? ['REFUSE', 'REQUIRE_ROLE'],
  );
  protected readonly locked = computed(() => !this.mayManage || !!this.rule()?.active);

  constructor() {
    this.form.controls.point.valueChanges.subscribe((key) => {
      // Another point has other facts, so the condition starts again.
      if (key !== this.pointKey()) {
        this.pointKey.set(key);
        this.condition.set(null);
      }
    });
    this.form.controls.name.valueChanges.subscribe((name) => {
      if (!this.rule() && !this.form.controls.key.dirty) {
        this.form.controls.key.setValue(
          name
            .toLowerCase()
            .replace(/[^a-z0-9]+/g, '-')
            .replace(/^-+|-+$/g, '')
            .slice(0, 60),
        );
      }
    });
    effect(() => {
      const id = this.id();
      untracked(() => void this.load(id));
    });
  }

  protected setTrial(fact: Fact, value: string): void {
    this.trial.update((trial) => ({ ...trial, [fact.key]: value }));
    this.verdict.set('');
  }

  protected summary(item: RuleHistoryItem): string {
    const rule = item.rule;
    const condition = describeCondition(rule['condition'] as Condition | null, this.facts());
    return `priority ${rule['priority']}, when ${condition.toLowerCase() === 'always' ? 'always' : condition}`;
  }

  protected async tryIt(rule: Rule): Promise<void> {
    const facts: Record<string, unknown> = {};
    for (const fact of this.facts()) {
      const value = this.trial()[fact.key];
      if (value !== undefined && value !== '') {
        facts[fact.key] = fact.type === 'BOOLEAN' ? value === 'true' : value;
      }
    }
    await this.state.run(async () => {
      const matches = await this.api.tryWith(rule.id, facts);
      this.verdict.set(matches ? 'The rule applies.' : 'The rule does not apply.');
    });
  }

  protected async save(): Promise<void> {
    this.form.markAllAsTouched();
    const values = this.form.getRawValue();
    if (values.action === 'REQUIRE_ROLE' && !values.role.trim()) {
      this.form.controls.role.setErrors({ required: true });
    }
    if (this.form.invalid) {
      return;
    }
    const changes = {
      name: values.name.trim(),
      description: values.description.trim() || null,
      priority: Number(values.priority),
      condition: this.condition(),
      action: values.action,
      role: values.action === 'REQUIRE_ROLE' ? values.role.trim() : null,
      message: values.message.trim(),
    };
    const existing = this.rule();
    let saved: Rule | undefined;
    const done = await this.state.run(async () => {
      saved = existing
        ? await this.api.update(existing.id, changes)
        : await this.api.create({ ...changes, key: values.key, point: values.point });
    });
    if (done && saved) {
      if (existing) {
        await this.show(saved);
      } else {
        await this.router.navigate([RULES_URL, saved.id]);
      }
    }
  }

  protected async switchTo(rule: Rule, active: boolean): Promise<void> {
    if (active) {
      const data: ConfirmDialogData = {
        title: `Switch on ${rule.name}?`,
        message: `From now on it is checked at “${rule.pointName}”. It cannot change while it is on.`,
        action: 'Switch on',
      };
      if (!(await this.confirm(data))) {
        return;
      }
    }
    await this.state.run(async () => this.show(await this.api.switchTo(rule.id, active)));
  }

  protected async remove(rule: Rule): Promise<void> {
    const data: ConfirmDialogData = {
      title: `Delete ${rule.name}?`,
      message: 'Its history is kept.',
      action: 'Delete',
    };
    if (!(await this.confirm(data))) {
      return;
    }
    const done = await this.state.run(async () => this.api.delete(rule.id));
    if (done) {
      await this.router.navigate([RULES_URL]);
    }
  }

  private async load(id: string | undefined): Promise<void> {
    await this.state.run(async () => {
      this.points.set(await this.api.points());
      if (id) {
        await this.show(await this.api.rule(id));
      } else if (!this.mayManage) {
        this.form.disable();
      }
    });
  }

  private async show(rule: Rule): Promise<void> {
    this.rule.set(rule);
    if (!this.points().some((one) => one.key === rule.point)) {
      // The point's module is switched off: keep showing the rule with what it has.
      this.points.update((points) => [
        ...points,
        { key: rule.point, name: rule.pointName, moduleId: '', facts: [], actions: [rule.action] },
      ]);
    }
    this.form.setValue(
      {
        point: rule.point,
        name: rule.name,
        key: rule.key,
        priority: rule.priority,
        action: rule.action,
        role: rule.role ?? '',
        message: rule.message,
        description: rule.description ?? '',
      },
      { emitEvent: false },
    );
    this.pointKey.set(rule.point);
    this.condition.set(rule.condition);
    this.form.controls.point.disable();
    this.form.controls.key.disable();
    if (this.locked()) {
      this.form.disable();
    } else {
      this.form.enable();
      this.form.controls.point.disable();
      this.form.controls.key.disable();
    }
    this.history.set(await this.api.history(rule.id));
  }

  private async confirm(data: ConfirmDialogData): Promise<boolean> {
    const dialog = this.dialog.open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, {
      data,
    });
    return (await firstValueFrom(dialog.afterClosed())) === true;
  }
}
