import { NgTemplateOutlet } from '@angular/common';
import { Component, effect, input, output, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';

export type FactType = 'NUMBER' | 'TEXT' | 'BOOLEAN' | 'DATE';
export type Operator = 'EQ' | 'NE' | 'GT' | 'GE' | 'LT' | 'LE' | 'IN';

/** Something a condition may look at, as a module declares it. */
export interface Fact {
  readonly key: string;
  readonly label: string;
  readonly type: FactType;
}

/**
 * A condition as the backend keeps it (decisions 49 and 53): a list under `all` or `any`, or one
 * comparison of a fact with a value.
 */
export interface Condition {
  readonly all?: readonly Condition[];
  readonly any?: readonly Condition[];
  readonly fact?: string;
  readonly operator?: Operator;
  readonly value?: unknown;
}

export const OPERATOR_LABELS: Record<Operator, string> = {
  EQ: 'is',
  NE: 'is not',
  GT: 'is more than',
  GE: 'is at least',
  LT: 'is less than',
  LE: 'is at most',
  IN: 'is one of',
};

const OPERATORS: Record<FactType, readonly Operator[]> = {
  NUMBER: ['EQ', 'NE', 'GT', 'GE', 'LT', 'LE', 'IN'],
  DATE: ['EQ', 'NE', 'GT', 'GE', 'LT', 'LE', 'IN'],
  TEXT: ['EQ', 'NE', 'IN'],
  BOOLEAN: ['EQ', 'NE'],
};

/** The backend allows three levels: groups in the first two, comparisons down to the third. */
const DEEPEST = 3;

interface Group {
  kind: 'group';
  mode: 'all' | 'any';
  items: Node[];
}

interface Comparison {
  kind: 'compare';
  fact: string;
  operator: Operator;
  value: string;
}

type Node = Group | Comparison;

/** The condition in words, such as "total is at least 1000 and currency is EUR". */
export function describeCondition(
  condition: Condition | null | undefined,
  facts: readonly Fact[],
): string {
  if (!condition) {
    return 'Always';
  }
  const words = (node: Condition, top: boolean): string => {
    const list = node.all ?? node.any;
    if (list) {
      const joined = list.map((member) => words(member, false)).join(node.all ? ' and ' : ' or ');
      return top || list.length < 2 ? joined : `(${joined})`;
    }
    const label = facts.find((fact) => fact.key === node.fact)?.label ?? node.fact ?? '?';
    const value = Array.isArray(node.value) ? node.value.join(', ') : String(node.value ?? '');
    const shown = value === 'true' ? 'yes' : value === 'false' ? 'no' : value;
    return `${label} ${OPERATOR_LABELS[node.operator ?? 'EQ']} ${shown}`;
  };
  return words(condition, true);
}

/**
 * Builds a condition with dropdowns: comparisons of the facts given, in groups that need all or any
 * of them. No condition means always.
 */
@Component({
  imports: [MatButtonModule, MatFormFieldModule, MatInputModule, MatSelectModule, NgTemplateOutlet],
  selector: 'app-condition-editor',
  styles: `
    .group {
      border-left: 3px solid var(--mds-accent-soft);
      padding: 0.25rem 0 0.25rem 0.75rem;
      display: flex;
      flex-direction: column;
      gap: 0.25rem;
    }
    .row {
      display: flex;
      flex-wrap: wrap;
      gap: 0.5rem;
      align-items: center;
    }
    .row mat-form-field {
      width: 11rem;
    }
    .row mat-form-field.mode {
      width: 9rem;
    }
    .always {
      margin: 0;
    }
  `,
  template: `
    @if (!root().items.length) {
      <p class="muted always">Always: no condition.</p>
    }
    <ng-container
      *ngTemplateOutlet="groupView; context: { $implicit: root(), depth: 1, parent: null }"
    />

    <ng-template #groupView let-group let-depth="depth" let-parent="parent">
      <div class="group">
        @if (group.items.length > 1 || parent) {
          <div class="row">
            <mat-form-field appearance="outline" class="mode" subscriptSizing="dynamic">
              <mat-label>Needs</mat-label>
              <mat-select
                [value]="group.mode"
                [disabled]="disabled()"
                (selectionChange)="group.mode = $event.value; changed()"
              >
                <mat-option value="all">All of these</mat-option>
                <mat-option value="any">Any of these</mat-option>
              </mat-select>
            </mat-form-field>
            @if (parent && !disabled()) {
              <button matButton type="button" (click)="remove(parent, group)">Remove group</button>
            }
          </div>
        }
        @for (item of group.items; track item) {
          @if (item.kind === 'compare') {
            <div class="row">
              <mat-form-field appearance="outline" subscriptSizing="dynamic">
                <mat-label>Fact</mat-label>
                <mat-select
                  [value]="item.fact"
                  [disabled]="disabled()"
                  (selectionChange)="setFact(item, $event.value)"
                >
                  @for (fact of facts(); track fact.key) {
                    <mat-option [value]="fact.key">{{ fact.label }}</mat-option>
                  }
                </mat-select>
              </mat-form-field>
              <mat-form-field appearance="outline" subscriptSizing="dynamic">
                <mat-label>Comparison</mat-label>
                <mat-select
                  [value]="item.operator"
                  [disabled]="disabled()"
                  (selectionChange)="item.operator = $event.value; changed()"
                >
                  @for (operator of operators(item); track operator) {
                    <mat-option [value]="operator">{{ labels[operator] }}</mat-option>
                  }
                </mat-select>
              </mat-form-field>
              @if (type(item) === 'BOOLEAN') {
                <mat-form-field appearance="outline" subscriptSizing="dynamic">
                  <mat-label>Value</mat-label>
                  <mat-select
                    [value]="item.value"
                    [disabled]="disabled()"
                    (selectionChange)="item.value = $event.value; changed()"
                  >
                    <mat-option value="true">Yes</mat-option>
                    <mat-option value="false">No</mat-option>
                  </mat-select>
                </mat-form-field>
              } @else {
                <mat-form-field appearance="outline" subscriptSizing="dynamic">
                  <mat-label>{{
                    item.operator === 'IN' ? 'Values, with commas' : 'Value'
                  }}</mat-label>
                  <input
                    matInput
                    [type]="inputType(item)"
                    [value]="item.value"
                    [disabled]="disabled()"
                    (input)="item.value = $any($event.target).value; changed()"
                  />
                </mat-form-field>
              }
              @if (!disabled()) {
                <button matButton type="button" (click)="remove(group, item)">Remove</button>
              }
            </div>
          } @else {
            <ng-container
              *ngTemplateOutlet="
                groupView;
                context: { $implicit: item, depth: depth + 1, parent: group }
              "
            />
          }
        }
        @if (!disabled()) {
          <div class="row">
            <button
              matButton
              type="button"
              [disabled]="!facts().length"
              (click)="addComparison(group)"
            >
              + Comparison
            </button>
            @if (depth + 1 < deepest) {
              <button
                matButton
                type="button"
                [disabled]="!facts().length"
                (click)="addGroup(group)"
              >
                + Group
              </button>
            }
          </div>
        }
      </div>
    </ng-template>
  `,
})
export class ConditionEditor {
  readonly facts = input.required<readonly Fact[]>();
  readonly condition = input<Condition | null | undefined>(null);
  readonly disabled = input(false);
  readonly conditionChange = output<Condition | null>();

  protected readonly labels = OPERATOR_LABELS;
  protected readonly deepest = DEEPEST;
  protected readonly root = signal<Group>({ kind: 'group', mode: 'all', items: [] });
  private emitted: Condition | null | undefined = undefined;

  constructor() {
    effect(() => {
      const condition = this.condition();
      // What this editor sent itself comes back through the input; keep the nodes being edited.
      if (condition !== this.emitted || this.emitted === undefined) {
        untracked(() => this.root.set(toGroup(condition)));
      }
    });
  }

  protected type(item: Comparison): FactType {
    return this.facts().find((fact) => fact.key === item.fact)?.type ?? 'TEXT';
  }

  protected operators(item: Comparison): readonly Operator[] {
    return OPERATORS[this.type(item)];
  }

  protected inputType(item: Comparison): string {
    if (item.operator === 'IN') {
      return 'text';
    }
    const type = this.type(item);
    return type === 'NUMBER' ? 'number' : type === 'DATE' ? 'date' : 'text';
  }

  protected setFact(item: Comparison, key: string): void {
    item.fact = key;
    if (!this.operators(item).includes(item.operator)) {
      item.operator = 'EQ';
    }
    item.value = this.type(item) === 'BOOLEAN' ? 'true' : '';
    this.changed();
  }

  protected addComparison(group: Group): void {
    const fact = this.facts()[0];
    group.items.push({
      kind: 'compare',
      fact: fact.key,
      operator: fact.type === 'NUMBER' ? 'GE' : 'EQ',
      value: fact.type === 'BOOLEAN' ? 'true' : '',
    });
    this.changed();
  }

  protected addGroup(group: Group): void {
    group.items.push({ kind: 'group', mode: group.mode === 'all' ? 'any' : 'all', items: [] });
    this.addComparison(group.items[group.items.length - 1] as Group);
  }

  protected remove(group: Group, item: Node): void {
    group.items = group.items.filter((other) => other !== item);
    this.changed();
  }

  protected changed(): void {
    this.emitted = toCondition(this.root(), this.facts());
    this.conditionChange.emit(this.emitted);
  }
}

function toGroup(condition: Condition | null | undefined): Group {
  if (!condition) {
    return { kind: 'group', mode: 'all', items: [] };
  }
  const node = toNode(condition);
  return node.kind === 'group' ? node : { kind: 'group', mode: 'all', items: [node] };
}

function toNode(condition: Condition): Node {
  const list = condition.all ?? condition.any;
  if (list) {
    return { kind: 'group', mode: condition.all ? 'all' : 'any', items: list.map(toNode) };
  }
  const value = Array.isArray(condition.value)
    ? condition.value.join(', ')
    : String(condition.value ?? '');
  return {
    kind: 'compare',
    fact: condition.fact ?? '',
    operator: condition.operator ?? 'EQ',
    value,
  };
}

/** Null when nothing is left; a group of one is sent as that one condition. */
function toCondition(node: Node, facts: readonly Fact[]): Condition | null {
  if (node.kind === 'compare') {
    const type = facts.find((fact) => fact.key === node.fact)?.type ?? 'TEXT';
    const one = (text: string): unknown => (type === 'BOOLEAN' ? text === 'true' : text.trim());
    const value =
      node.operator === 'IN'
        ? node.value
            .split(',')
            .map((part) => part.trim())
            .filter((part) => part)
            .map(one)
        : one(node.value);
    return { fact: node.fact, operator: node.operator, value };
  }
  const members = node.items
    .map((item) => toCondition(item, facts))
    .filter((member): member is Condition => member !== null);
  if (!members.length) {
    return null;
  }
  if (members.length === 1 && node.items.length === 1) {
    return members[0];
  }
  return node.mode === 'all' ? { all: members } : { any: members };
}
