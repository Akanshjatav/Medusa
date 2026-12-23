import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { APP_CONFIG } from '../../core/config/app-config';
import { Condition, Fact } from '../../core/ui/condition-editor';

// The permissions of RulesModule in the backend.
export const READ_RULES = 'rules.read';
export const MANAGE_RULES = 'rules.manage';

/** Where the pages live, as registered in the manifest. */
export const RULES_URL = '/apps/rules';

export interface Page<T> {
  readonly items: readonly T[];
  readonly page: number;
  readonly size: number;
  readonly totalItems: number;
}

export type RuleAction = 'REFUSE' | 'REQUIRE_ROLE';
export type RuleEvent = 'CREATED' | 'CHANGED' | 'ACTIVATED' | 'DEACTIVATED' | 'DELETED';

export const ACTION_LABELS: Record<RuleAction, string> = {
  REFUSE: 'Refuse, with the message',
  REQUIRE_ROLE: 'Also needs a role',
};

/** A moment in a module where rules are checked, with what rules there may look at and do. */
export interface RulePoint {
  readonly key: string;
  readonly name: string;
  readonly moduleId: string;
  readonly facts: readonly Fact[];
  readonly actions: readonly RuleAction[];
}

export interface Rule {
  readonly id: string;
  readonly key: string;
  readonly name: string;
  readonly description: string | null;
  readonly point: string;
  readonly pointName: string;
  /** False while the point's module is switched off: the rule is then not checked. */
  readonly pointAvailable: boolean;
  readonly priority: number;
  readonly active: boolean;
  readonly condition: Condition | null;
  readonly action: RuleAction;
  readonly role: string | null;
  readonly message: string;
  readonly createdAt: string;
  readonly updatedAt: string;
}

export interface RuleChanges {
  readonly name: string;
  readonly description: string | null;
  readonly priority: number;
  readonly condition: Condition | null;
  readonly action: RuleAction;
  readonly role: string | null;
  readonly message: string;
}

export interface NewRule extends RuleChanges {
  readonly key: string;
  readonly point: string;
}

export interface RuleHistoryItem {
  readonly event: RuleEvent;
  readonly actor: string;
  readonly at: string;
  readonly rule: Readonly<Record<string, unknown>>;
}

/** The business rules of the logged-in user's organization. */
@Injectable({ providedIn: 'root' })
export class RulesApi {
  private readonly http = inject(HttpClient);
  private readonly url = `${inject(APP_CONFIG).apiBaseUrl}/api/v1/rules`;

  points(): Promise<readonly RulePoint[]> {
    return firstValueFrom(this.http.get<readonly RulePoint[]>(`${this.url}/points`));
  }

  rules(page: number, size: number, point?: string, active?: boolean): Promise<Page<Rule>> {
    const params = {
      page,
      size,
      ...(point ? { point } : {}),
      ...(active === undefined ? {} : { active }),
    };
    return firstValueFrom(this.http.get<Page<Rule>>(this.url, { params }));
  }

  rule(id: string): Promise<Rule> {
    return firstValueFrom(this.http.get<Rule>(this.at(id)));
  }

  history(id: string): Promise<readonly RuleHistoryItem[]> {
    return firstValueFrom(this.http.get<readonly RuleHistoryItem[]>(`${this.at(id)}/history`));
  }

  /** Whether the rule's condition holds for the facts. Changes nothing. */
  async tryWith(id: string, facts: Readonly<Record<string, unknown>>): Promise<boolean> {
    const result = await firstValueFrom(
      this.http.post<{ matches: boolean }>(`${this.at(id)}/try`, { facts }),
    );
    return result.matches;
  }

  create(rule: NewRule): Promise<Rule> {
    return firstValueFrom(this.http.post<Rule>(this.url, rule));
  }

  update(id: string, changes: RuleChanges): Promise<Rule> {
    return firstValueFrom(this.http.put<Rule>(this.at(id), changes));
  }

  switchTo(id: string, active: boolean): Promise<Rule> {
    return firstValueFrom(
      this.http.post<Rule>(`${this.at(id)}/${active ? 'activate' : 'deactivate'}`, null),
    );
  }

  delete(id: string): Promise<void> {
    return firstValueFrom(this.http.delete<void>(this.at(id)));
  }

  private at(id: string): string {
    return `${this.url}/${encodeURIComponent(id)}`;
  }
}
